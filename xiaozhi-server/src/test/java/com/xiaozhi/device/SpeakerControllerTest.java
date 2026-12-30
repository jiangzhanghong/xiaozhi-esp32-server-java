package com.xiaozhi.device;

import com.xiaozhi.ai.stt.SpeakerRecognition;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.device.service.SpeakerProfileStore;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.*;

class SpeakerControllerTest {
    private static final String MAC = "02:11:22:33:44:55";

    @Test
    void enrollmentRequiresConsentMacAndConfiguredModel() throws Exception {
        SpeakerRecognition recognition = mock(SpeakerRecognition.class);
        SpeakerProfileStore store = mock(SpeakerProfileStore.class);
        SpeakerController controller = new SpeakerController(Optional.of(recognition), store);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent(new byte[]{1, 2});

        assertThat(controller.enroll(MAC, "甲", false, request).getCode()).isEqualTo(400);
        assertThat(controller.enroll("not-a-mac", "甲", true, request).getCode()).isEqualTo(400);
        assertThat(controller.enroll(MAC, "甲/乙", true, request).getCode()).isEqualTo(400);
        try (var user = mockStatic(CurrentUser.class)) {
            user.when(CurrentUser::id).thenReturn(7);
            when(recognition.enroll(eq(7), eq(MAC), eq("甲"), aryEq(new byte[]{1, 2}))).thenReturn(true);
            assertThat(controller.enroll(MAC, "甲", true, request).getCode()).isEqualTo(200);
        }
        SpeakerController absent = new SpeakerController(Optional.empty(), store);
        assertThat(absent.enroll(MAC, "甲", true, request).getCode()).isEqualTo(400);
        verifyNoInteractions(store);
    }

    @Test
    void unknownSpeakerAndDeleteAreScopedToCurrentUser() throws Exception {
        SpeakerRecognition recognition = mock(SpeakerRecognition.class);
        SpeakerProfileStore store = mock(SpeakerProfileStore.class);
        SpeakerController controller = new SpeakerController(Optional.of(recognition), store);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent(new byte[]{3});
        try (var user = mockStatic(CurrentUser.class)) {
            user.when(CurrentUser::id).thenReturn(7);
            when(recognition.identify(eq(7), eq(MAC), aryEq(new byte[]{3}))).thenReturn(Optional.empty());
            assertThat(controller.identify(MAC, true, request).getData()).containsEntry("speaker", "");
            when(store.delete(7, MAC, "甲")).thenReturn(true);
            assertThat(controller.remove(MAC, "甲").getCode()).isEqualTo(200);
            verify(store).delete(7, MAC, "甲");
        }
        assertThat(controller.identify(MAC, false, request).getCode()).isEqualTo(400);
    }
}
