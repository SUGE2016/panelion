package com.cloume.maps.security;

import static org.junit.Assert.*;

import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.impl.Frame;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class NetworkSecurityTest {
    @Test
    public void validFrameAndRecoveryConfigurationRemainUsable() throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setAutomaticRecoveryEnabled(true);
        factory.setTopologyRecoveryEnabled(true);
        assertTrue(factory.isAutomaticRecoveryEnabled());
        byte[] frame = {3, 0, 1, 0, 0, 0, 1, 42, (byte) 0xce};
        Frame parsed =
                Frame.readFrom(new DataInputStream(new ByteArrayInputStream(frame)), () -> 4096);
        assertArrayEquals(new byte[] {42}, parsed.getPayload());
    }

    @Test
    public void oversizedBrokerFrameIsRejectedBeforePayloadAllocation() {
        byte[] header = {3, 0, 1, 0x7f, (byte) 0xff, (byte) 0xff, (byte) 0xff};
        assertThrows(
                IOException.class,
                () ->
                        Frame.readFrom(
                                new DataInputStream(new ByteArrayInputStream(header)), () -> 4096));
    }

    private void tlsRequest(String hostname, boolean accepted) throws Exception {
        HeldCertificate certificate =
                new HeldCertificate.Builder()
                        .commonName(hostname)
                        .addSubjectAlternativeName(hostname)
                        .build();
        HandshakeCertificates serverCerts =
                new HandshakeCertificates.Builder().heldCertificate(certificate).build();
        HandshakeCertificates trusted =
                new HandshakeCertificates.Builder()
                        .addTrustedCertificate(certificate.certificate())
                        .build();
        try (MockWebServer server = new MockWebServer()) {
            server.useHttps(serverCerts.sslSocketFactory(), false);
            server.enqueue(new MockResponse().setBody("ok"));
            server.start();
            OkHttpClient client =
                    new OkHttpClient.Builder()
                            .sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager())
                            .callTimeout(5, TimeUnit.SECONDS)
                            .build();
            Request request = new Request.Builder().url(server.url("/")).build();
            try {
                if (accepted) {
                    try (Response response = client.newCall(request).execute()) {
                        assertEquals("ok", response.body().string());
                    }
                } else {
                    assertThrows(
                            javax.net.ssl.SSLPeerUnverifiedException.class,
                            () -> client.newCall(request).execute());
                }
            } finally {
                client.connectionPool().evictAll();
                client.dispatcher().executorService().shutdown();
            }
        }
    }

    @Test
    public void trustedMatchingCertificateSucceeds() throws Exception {
        tlsRequest("localhost", true);
    }

    @Test
    public void trustedCertificateForDifferentHostIsRejected() throws Exception {
        tlsRequest("other.invalid", false);
    }
}
