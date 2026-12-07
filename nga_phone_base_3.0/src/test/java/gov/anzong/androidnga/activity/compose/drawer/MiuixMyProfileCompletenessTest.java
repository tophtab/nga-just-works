package gov.anzong.androidnga.activity.compose.drawer;

import static org.junit.Assert.*;

import gov.anzong.androidnga.http.OnHttpCallBack;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;
import org.junit.Test;
import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;

/** Real ProfileData -> production TaskLoader -> immutable embedded snapshot, with no HTTP. */
public class MiuixMyProfileCompletenessTest {
    @Test public void contactAndMoneyFromLegacyDtoRemainAvailableToEmbeddedRenderer() throws Exception {
        MiuixMyProfileDetails details = map(completeDto());
        List<String> values = snapshotStrings(details);
        assertTrue("Embedded DTO drops the legacy email", values.contains("masked-email@test.invalid"));
        assertTrue("Embedded DTO drops the legacy phone", values.contains("masked-phone-value"));
        assertTrue("Keep raw money for the legacy gold/silver/copper presentation", values.contains("123456"));
    }

    @Test public void everyAdminForumAndReputationRowSurvivesProductionMapping() throws Exception {
        List<String> values = snapshotStrings(map(completeDto()));
        for (String required : Arrays.asList("-7", "站务管理测试", "414", "软件管理测试", "版面关系甲", "17", "版面关系乙", "-3")) {
            assertTrue("Embedded snapshot lost a legacy admin/reputation value: " + required, values.contains(required));
        }
    }

    @Test public void mappedCollectionsDoNotAliasMutableLegacyDtoLists() throws Exception {
        ProfileData dto = completeDto();
        MiuixMyProfileDetails details = map(dto);
        dto.getAdminForums().clear();
        dto.getReputationEntryList().clear();
        List<String> values = snapshotStrings(details);
        assertTrue("Snapshot must copy all admin forum rows before DTO reuse", values.contains("站务管理测试"));
        assertTrue("Snapshot must copy all reputation rows before DTO reuse", values.contains("版面关系乙"));
    }

    @Test public void existingIdentityFameAndCompleteBbcodeRemainLosslessBeforeRendering() {
        ProfileData dto = completeDto();
        MiuixMyProfileDetails details = map(dto);
        assertEquals("101", details.getUid());
        assertEquals("服务器名字", details.getName());
        assertEquals("1.5", details.getFame());
        assertEquals(dto.getSign(), details.getSignature());
        assertTrue(details.getSignature().contains("[url="));
        assertTrue(details.getSignature().contains("[img]"));
        assertTrue(details.getSignature().contains("第九行"));
    }

    @Test public void structuredLegacyFlagsNeverBecomeRawMuteTimeOrAssumedBan() throws Exception {
        ProfileData dto = completeDto();
        String flag = "{\"0\":123,\"1\":107,\"9\":\"客户端皮肤\"}";
        dto.setMuted(true);
        dto.setMutedTime(flag);
        MiuixMyProfileDetails details = map(dto);
        assertEquals("其他账号标记", details.getStatus());
        assertFalse("Extending fields must not leak the parser's raw flag JSON", snapshotStrings(details).contains(flag));
    }

    @Test public void malformedAndOverflowingMoneyAreSafeWithoutDiscardingRawDtoValue() {
        for (String value : Arrays.asList("not-a-number", "", "N/A")) {
            ProfileData dto = completeDto(); dto.setMoney(value);
            MiuixMyProfileDetails details = map(dto);
            assertEquals(value, details.getMoney());
            assertEquals("0 金 · 0 银 · 0 铜", details.getMoneyLabel());
        }
        ProfileData dto = completeDto();
        assertEquals("12 金 · 34 银 · 56 铜", map(dto).getMoneyLabel());
        dto.setMoney("9999999999999999999999999999999999999999");
        assertTrue(map(dto).getMoneyLabel().endsWith("99 银 · 99 铜"));
    }

    @Test public void nullAndEmptyCollectionsRemainExplicitImmutableEmptySnapshots() {
        ProfileData dto = completeDto(); dto.setAdminForums(null); dto.setReputationEntryList(null);
        MiuixMyProfileDetails details = map(dto);
        assertTrue(details.getAdminForums().isEmpty()); assertTrue(details.getReputations().isEmpty());
        dto.setAdminForums(new ArrayList<>()); dto.setReputationEntryList(new ArrayList<>());
        assertTrue(map(dto).getAdminForums().isEmpty());
    }

    @Test public void realMuteTimeSurvivesButNoMuteOrStructuredFlagsExposeNoTime() {
        ProfileData dto = completeDto(); dto.setMuted(true); dto.setMutedTime("2026-01-01");
        assertEquals("2026-01-01", map(dto).getMutedTime());
        dto.setMuted(false); assertNull(map(dto).getMutedTime());
        dto.setMuted(true); dto.setMutedTime("  [123, 107]"); assertNull(map(dto).getMutedTime());
        dto.setMutedTime("N/A"); assertNull(map(dto).getMutedTime());
    }

    @Test(expected = UnsupportedOperationException.class) public void publishedAdminRowsCannotBeMutatedThroughJava() {
        map(completeDto()).getAdminForums().clear();
    }

    private static ProfileData completeDto() {
        ProfileData dto = new ProfileData();
        dto.setUid("101");
        dto.setUserName("服务器名字");
        dto.setAvatarUrl("https://example.test/avatar.png");
        dto.setEmailAddress("masked-email@test.invalid");
        dto.setPhoneNumber("masked-phone-value");
        dto.setMemberGroup("会员");
        dto.setPostCount("321");
        dto.setRegisterDate("2020-01-02 03:04:05");
        dto.setMoney("123456");
        dto.setFrame("15");
        dto.ipLoc = "上海";
        dto.setSign("[b]第一行[/b]\n第二行\n第三行\n第四行\n第五行\n第六行\n第七行\n第八行\n第九行"
                + "[url=https://example.test/sign]链接[/url][img]https://example.test/sign.png[/img]");
        dto.setAdminForums(new ArrayList<>(Arrays.asList(
                new AdminForumsData("-7", "站务管理测试"), new AdminForumsData("414", "软件管理测试"))));
        dto.setReputationEntryList(new ArrayList<>(Arrays.asList(
                new ReputationData("版面关系甲", "17"), new ReputationData("版面关系乙", "-3"))));
        return dto;
    }

    private static MiuixMyProfileDetails map(ProfileData dto) {
        AtomicReference<OnHttpCallBack<ProfileData>> callback = new AtomicReference<>();
        AtomicReference<MiuixMyProfileDetails> result = new AtomicReference<>();
        MiuixMyProfileTaskLoader loader = new MiuixMyProfileTaskLoader((query, completion) -> {
            assertEquals("uid=101", query);
            callback.set(completion);
            return () -> {};
        });
        loader.load("101", value -> { result.set(value); return Unit.INSTANCE; });
        callback.get().onSuccess(dto);
        assertNotNull("The real production mapping must publish a snapshot", result.get());
        return result.get();
    }

    // Inspect values rather than require a not-yet-produced property/type name. This compiles
    // against today's API and accepts either immutable nested rows or equivalent value types.
    private static List<String> snapshotStrings(Object value) throws Exception {
        List<String> out = new ArrayList<>();
        collect(value, out, Collections.newSetFromMap(new IdentityHashMap<>()));
        return out;
    }

    private static void collect(Object value, List<String> out, Set<Object> seen) throws Exception {
        if (value == null) return;
        if (value instanceof String) { out.add((String) value); return; }
        if (!seen.add(value)) return;
        if (value instanceof Iterable<?>) {
            for (Object element : (Iterable<?>) value) collect(element, out, seen);
            return;
        }
        String name = value.getClass().getName();
        if (!name.startsWith("gov.anzong.androidnga.activity.compose.drawer.") && !name.startsWith("sp.phone.http.bean.")) return;
        for (Field field : value.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
            field.setAccessible(true);
            collect(field.get(value), out, seen);
        }
    }
}
