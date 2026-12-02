package org.compresso.tv;

import java.net.URI;
import java.net.URISyntaxException;

final class MediaAddress {
    private MediaAddress() {}

    static boolean isHttps(String value) {
        if (value == null) return false;
        try {
            URI address = new URI(value);
            return "https".equalsIgnoreCase(address.getScheme()) && address.getHost() != null
                && address.getRawUserInfo() == null;
        } catch (URISyntaxException error) {
            return false;
        }
    }
}
