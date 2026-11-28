package com.cloume.maps.flexibleKanban.license;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;

class LicenseGateModeTest {
    @Test void internalSelfUseDoesNotRequireSignedLicense() throws Exception {
        LicenseGate gate = new LicenseGate("");
        gate.loadKey();
        assertTrue(gate.allowOpen(new MockHttpServletResponse()));
        MockHttpServletResponse status = new MockHttpServletResponse();
        gate.writeStatus(status);
        assertTrue(status.getContentAsString().contains("internal-self-use"));
        assertTrue(status.getContentAsString().contains("\"signedLicenseValid\":false"));
    }
    @Test void signedLicenseModeRejectsMissingLicense() throws Exception {
        LicenseGate gate = new LicenseGate("");
        ReflectionTestUtils.setField(gate, "licenseRequired", true);
        gate.loadKey();
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(gate.allowOpen(response));
        assertTrue(response.getContentAsString().contains("-403"));
    }
}
