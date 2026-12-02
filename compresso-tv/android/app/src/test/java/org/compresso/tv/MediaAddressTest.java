package org.compresso.tv;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MediaAddressTest {
    @Test public void acceptsHttpsMediaAndListUrls() {
        assertTrue(MediaAddress.isHttps("https://example.com/live.m3u8?quality=hd"));
        assertTrue(MediaAddress.isHttps("https://example.com:8443/list.json"));
    }

    @Test public void rejectsInvalidAndCredentialBearingUrls() {
        assertFalse(MediaAddress.isHttps(null));
        assertFalse(MediaAddress.isHttps("https:///list.m3u"));
        assertFalse(MediaAddress.isHttps("https://name:secret@example.com"));
        assertFalse(MediaAddress.isHttps("http://example.com/list.m3u"));
        assertFalse(MediaAddress.isHttps("file:///sdcard/list.m3u"));
    }
}
