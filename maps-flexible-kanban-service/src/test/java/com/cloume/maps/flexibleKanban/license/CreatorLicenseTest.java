package com.cloume.maps.flexibleKanban.license;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cloume.maps.flexibleKanban.controller.*;
import com.cloume.maps.flexibleKanban.security.access.*;
import com.cloume.maps.flexibleKanban.service.Impl.AuthoringController;
import com.cloume.maps.flexibleKanban.service.Impl.WorkflowReleaseController;
import com.cloume.maps.flexibleKanban.workflow.routing.ScopedWorkflowController;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Base64;

class CreatorLicenseTest {
    @TempDir Path dir;

    private final LicenseGate gate = new LicenseGate("");

    @Test
    void checkBeforeEditingEvenInSharedModeOrAsAdmin() throws Exception {
        var access = mock(AppAccess.class);
        var mvc =
                MockMvcBuilders.standaloneSetup(
                                mock(AppAccessController.class),
                                mock(AppController.class),
                                mock(PageController.class),
                                mock(PanelController.class),
                                mock(WidgetController.class),
                                mock(AuthoringController.class),
                                mock(WorkflowReleaseController.class),
                                mock(ScopedWorkflowController.class))
                        .addInterceptors(new AppAccessGate(access, mock(AppResources.class), gate))
                        .build();
        mvc.perform(get("/api/access/apps/demo/editor")).andExpect(status().isOk());
        ReflectionTestUtils.setField(gate, "licenseRequired", true);
        gate.loadKey();
        for (boolean controlled : new boolean[] {false, true}) {
            when(access.controlled()).thenReturn(controlled);
            when(access.admin()).thenReturn(true);
            for (var request :
                    java.util.List.of(
                            get("/api/access/apps/demo/editor"),
                            get("/pages"),
                            get("/panels").param("type", "0"),
                            put("/pages"),
                            delete("/app"),
                            post("/widgets/create"),
                            post("/app/publishApp"),
                            post("/api/v2/workflow/changes"),
                            post("/api/v2/workflow/releases"),
                            post("/api/v2/workflow/delegations"))) {
                mvc.perform(request).andExpect(status().isForbidden());
            }
        }
        mvc.perform(get("/app/list")).andExpect(status().isOk());
        mvc.perform(get("/pages").param("type", "1")).andExpect(status().isOk());
        mvc.perform(get("/pages/page")).andExpect(status().isOk());
        mvc.perform(post("/api/v2/workflow/requests")).andExpect(status().isBadRequest());
    }

    @Test
    void signedEntitlementsAreRecheckedOnEveryEdit() throws Exception {
        var file = dir.resolve("license");
        var license = new LicenseGate(file.toString());
        var keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        ReflectionTestUtils.setField(license, "licenseRequired", true);
        ReflectionTestUtils.setField(license, "publicKey", keys.getPublic());
        for (String features :
                new String[] {
                    "",
                    ",\"features\":[\"creator\"]",
                    ",\"features\":[\"viewer\"]",
                    ",\"features\":[]",
                    "expired"
                }) {
            boolean expired = features.equals("expired");
            byte[] body =
                    ("{\"customer\":\"test\",\"expires\":\""
                                    + (expired ? "2000-01-01\"" : "2099-01-01\"" + features)
                                    + "}")
                            .getBytes(StandardCharsets.UTF_8);
            var signer = Signature.getInstance("Ed25519");
            signer.initSign(keys.getPrivate());
            signer.update(body);
            var encoder = Base64.getUrlEncoder().withoutPadding();
            Files.writeString(
                    file,
                    encoder.encodeToString(body) + "." + encoder.encodeToString(signer.sign()));
            boolean enabled = features.isEmpty() || features.contains("creator");
            if (enabled) license.requireCreator();
            else assertThrows(ResponseStatusException.class, license::requireCreator);
            assertEquals(!expired, license.allowOpen(new MockHttpServletResponse()));
            var status = new MockHttpServletResponse();
            license.writeStatus(status);
            assertTrue(status.getContentAsString().contains("\"creatorAllowed\":" + enabled));
        }
        Files.writeString(file, "invalid");
        assertThrows(ResponseStatusException.class, license::requireCreator);
    }
}
