package com.cloume.maps.flexibleKanban.config;


import com.amazonaws.auth.AWSStaticCredentialsProvider;
import com.amazonaws.auth.BasicAWSCredentials;
import com.amazonaws.client.builder.AwsClientBuilder;
import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.AmazonS3ClientBuilder;
import com.amazonaws.services.s3.model.AmazonS3Exception;
import com.amazonaws.services.s3.model.ListObjectsV2Request;
import com.amazonaws.services.s3.model.ListObjectsV2Result;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.S3ObjectSummary;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.Date;
import java.util.UUID;


@Component
@Log4j2
public class S3Config {

    @Value("${s3.endpoint}")
    private String endpoint;

    @Value("${s3.accessKey}")
    private String accessKey;

    @Value("${s3.accessValue}")
    private String accessValue;

    @Value("${s3.bucket}")
    private String bucket;

    private AmazonS3 client;

    public boolean createBudget() {
        try {
            if (client == null) {
                client = AmazonS3ClientBuilder.standard()
                        .withEndpointConfiguration(new AwsClientBuilder.EndpointConfiguration(endpoint, "us-east-1"))
                        .withPathStyleAccessEnabled(true)
                        .withCredentials(new AWSStaticCredentialsProvider(new BasicAWSCredentials(accessKey, accessValue)))
                        .build();
            }
            ensureBucket();
        } catch (Exception e) {
            log.error(e.toString());
            return false;
        }
        return true;
    }

    private void ensureBucket() {
        try {
            client.headBucket(new com.amazonaws.services.s3.model.HeadBucketRequest(bucket));
        } catch (AmazonS3Exception e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
            client.createBucket(bucket);
            log.info("s3 bucket ready: {}", bucket);
        }
    }

    public void upload(MultipartFile file, String fileName) throws Exception {
        putBytes(fileName, file.getBytes());
    }

    private static final String PRIVATE = "panelion-app-attachments/";

    private String attachmentKey(String appId, UUID id) {
        if (!appId.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalArgumentException("Invalid App ID");
        return PRIVATE + appId + "/" + id;
    }

    public void putAttachment(String appId, UUID id, MultipartFile file) throws Exception {
        if (!createBudget() || client == null) throw new IllegalStateException("对象存储不可用");
        ObjectMetadata meta = new ObjectMetadata();
        meta.setContentLength(file.getSize());
        try (InputStream input = file.getInputStream()) {
            client.putObject(bucket, attachmentKey(appId, id), input, meta);
        }
    }

    public InputStream openAttachment(String appId, UUID id) {
        if (!createBudget() || client == null) throw new IllegalStateException("对象存储不可用");
        return client.getObject(bucket, attachmentKey(appId, id)).getObjectContent();
    }

    private String objectKey(String fileName) {
        if (fileName == null) {
            return "";
        }
        String key = fileName.replace('\\', '/').trim();
        while (key.startsWith("/")) {
            key = key.substring(1);
        }
        // Catalog scripts, legacy downloads and presigned URLs cannot address App attachments.
        if (key.contains(PRIVATE) || key.contains("../") || key.endsWith("/.."))
            throw new IllegalArgumentException("Reserved object key");
        return key;
    }

    public String putBytes(String objectName, byte[] bytes) throws Exception {
        if (!createBudget() || client == null) {
            throw new IllegalStateException("对象存储不可用");
        }
        String key = objectKey(objectName);
        ObjectMetadata meta = new ObjectMetadata();
        meta.setContentLength(bytes.length);
        client.putObject(bucket, key, new ByteArrayInputStream(bytes), meta);
        return key;
    }

    public InputStream getFileInputStream(String fileName) throws Exception {
        if (!createBudget() || client == null) {
            throw new IllegalStateException("对象存储不可用");
        }
        return client.getObject(bucket, objectKey(fileName)).getObjectContent();
    }

    public String urlPath(String fileName) {
        if (!createBudget() || client == null) {
            throw new IllegalStateException("对象存储不可用");
        }
        Date expiry = new Date(System.currentTimeMillis() + 24L * 60 * 60 * 1000);
        URL url = client.generatePresignedUrl(bucket, objectKey(fileName), expiry);
        return url.toString();
    }

    public boolean removeObject(String objectName) {
        try {
            if (!createBudget() || client == null) {
                return false;
            }
            client.deleteObject(bucket, objectKey(objectName));
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public void listObjectRemove(String objectName) {
        if (!createBudget() || client == null) {
            throw new IllegalStateException("对象存储不可用");
        }
        ListObjectsV2Result listed = client.listObjectsV2(
                new ListObjectsV2Request().withBucketName(bucket).withPrefix(objectName));
        for (S3ObjectSummary item : listed.getObjectSummaries()) {
            client.deleteObject(bucket, item.getKey());
        }
    }

}
