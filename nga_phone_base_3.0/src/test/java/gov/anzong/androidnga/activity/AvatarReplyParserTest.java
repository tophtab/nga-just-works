package gov.anzong.androidnga.activity;

import org.junit.Test;
import static org.junit.Assert.*;

public class AvatarReplyParserTest {
    @Test public void rejectsConflictingErrorAndAcceptsExistingJavascriptMarkers() {
        String success = "{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}";
        assertTrue(AvatarReplyParser.isSuccess("window.script_muti_get_var_store=" + success + ";/*$js$*/"));
        assertFalse(AvatarReplyParser.isSuccess("{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"},\"error\":{\"0\":\"denied\"}}"));
    }

    @Test public void onlyDataEnvelopeWithKnownServerSuccessCanRefresh() {
        assertTrue(AvatarReplyParser.isSuccess("window.script_muti_get_var_store={\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}};"));
        assertFalse(AvatarReplyParser.isSuccess("{\"error\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}"));
        assertFalse(AvatarReplyParser.isSuccess("{\"data\":{\"0\":\"失败\"}}"));
        assertFalse(AvatarReplyParser.isSuccess("{\"data\":{}}"));
        assertFalse(AvatarReplyParser.isSuccess("{\"data\":[]}"));
        assertFalse(AvatarReplyParser.isSuccess("<html>操作成功 你可能需要重新登录以显示新的头像</html>"));
        assertFalse(AvatarReplyParser.isSuccess(null));
    }
}
