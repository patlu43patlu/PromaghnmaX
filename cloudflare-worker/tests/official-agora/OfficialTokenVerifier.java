package io.agora.media;

import java.util.List;
import java.util.Map;

/**
 * Test adapter around Agora's pinned, upstream AccessToken2 parser/verifier.
 * The AccessToken2 implementation itself is downloaded from AgoraIO/Tools by CI.
 */
public final class OfficialTokenVerifier {
    public static void main(String[] args) {
        if (args.length != 4) {
            throw new IllegalArgumentException("Expected token, App Certificate, channel, and UID");
        }

        String token = args[0];
        String appCertificate = args[1];
        String expectedChannel = args[2];
        String expectedUid = args[3];

        AccessToken2 parser = new AccessToken2();
        if (!parser.parse(token)) {
            throw new IllegalStateException("Agora official parser rejected the token");
        }
        if (!parser.verifySignature(appCertificate)) {
            throw new IllegalStateException("Agora official signature verification failed");
        }

        List<AccessToken2.Service> rtcServices = parser.getServices((short) 1);
        if (rtcServices.size() != 1 || !(rtcServices.get(0) instanceof AccessToken2.ServiceRtc)) {
            throw new IllegalStateException("Expected exactly one official RTC service");
        }

        AccessToken2.ServiceRtc rtc = (AccessToken2.ServiceRtc) rtcServices.get(0);
        if (!expectedChannel.equals(rtc.getChannelName())) {
            throw new IllegalStateException("Unexpected RTC channel");
        }
        if (!expectedUid.equals(rtc.getUid())) {
            throw new IllegalStateException("Unexpected RTC UID");
        }

        Map<Short, Integer> privileges = rtc.getPrivileges();
        if (privileges.size() != 4) {
            throw new IllegalStateException("Expected four RTC privileges");
        }
        for (short privilege = 1; privilege <= 4; privilege++) {
            if (!Integer.valueOf(3600).equals(privileges.get(privilege))) {
                throw new IllegalStateException("Unexpected RTC privilege " + privilege);
            }
        }

        System.out.println("Official Agora AccessToken2 parser and signature verification: PASS");
    }
}
