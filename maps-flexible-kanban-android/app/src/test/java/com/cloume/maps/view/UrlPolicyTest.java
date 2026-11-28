package com.cloume.maps.view;

import static org.junit.Assert.*;

import org.junit.Test;

public class UrlPolicyTest {
    @Test
    public void acceptsSameOriginWithDefaultPort() {
        assertTrue(
                UrlPolicy.sameOrigin(
                        "https://example.test/start", "https://example.test:443/next"));
    }

    @Test
    public void rejectsOtherOriginAndDowngrade() {
        for (String target :
                new String[] {
                    "https://evil.test",
                    "http://example.test",
                    "https://example.test:444",
                    "https://example.test.evil.test"
                }) {
            assertFalse(UrlPolicy.sameOrigin("https://example.test", target));
        }
    }

    @Test
    public void rejectsLocalAndInvalidUrls() {
        assertFalse(UrlPolicy.sameOrigin("file:///private", "file:///private"));
        assertFalse(UrlPolicy.sameOrigin(null, "https://example.test"));
    }

    @Test
    public void deniesEvenSameOriginSubframes() {
        assertFalse(
                UrlPolicy.acceptsBridge(
                        "https://board.test", "https://board.test", "https://board.test", false));
    }

    @Test
    public void deniesCrossOriginIframeAndForeignMainPage() {
        assertFalse(
                UrlPolicy.acceptsBridge(
                        "https://board.test", "https://board.test", "https://evil.test", false));
        assertFalse(
                UrlPolicy.acceptsBridge(
                        "https://board.test", "https://evil.test", "https://board.test", true));
    }

    @Test
    public void acceptsOnlyConfiguredMainFrame() {
        assertTrue(
                UrlPolicy.acceptsBridge(
                        "https://board.test",
                        "https://board.test/page",
                        "https://board.test",
                        true));
    }

    @Test
    public void originRulesContainNoPathOrWildcard() {
        assertEquals("https://board.test:443", UrlPolicy.origin("https://board.test/path?q=1"));
        assertNull(UrlPolicy.origin("file:///private"));
    }
}
