from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[3]
MAIN = ROOT / "src/main/java"
ACTIVITY = MAIN / "gov/anzong/androidnga/activity/ProfileActivity.java"
CACHE = MAIN / "sp/phone/profile/ProfileDataCache.java"
ACCOUNTS = MAIN / "sp/phone/profile/ProfileDataCacheAccounts.java"
STORE = MAIN / "sp/phone/profile/ProfileCacheStore.java"
MIUIX = MAIN / "gov/anzong/androidnga/activity/compose/drawer/MiuixMyProfileAccountCache.kt"


def compact(text: str) -> str:
    return re.sub(r"\s+", "", text)


class ProfileActivityCacheContractTest(unittest.TestCase):
    def test_cache_exists_and_activity_uses_it_for_self_profile_loading(self):
        self.assertTrue(CACHE.exists(), "self profile data must use the dedicated TTL/session cache")
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        self.assertIn("ProfileDataCache.getInstance()", activity)
        self.assertIn("cache.onAccountChanged", compact(ACCOUNTS.read_text(encoding="utf-8")))
        self.assertIn("mProfileDataCache.beginRequest", activity)
        self.assertIn("mProfileDataCache.get", activity)
        self.assertIn("mProfileDataCache.put", activity)

    def test_loading_applies_only_to_self_and_keeps_both_existing_presentations(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        self.assertIn("MiuixOtherProfileView.create(this,mParams,intent)", activity)
        self.assertIn("inflate(R.layout.activity_user_profile,null)", activity)
        self.assertIn("MiuixProfileStyle.style(classic)", activity)
        self.assertIn("mProfileAccounts.isSelfTarget(mParams)", activity)

    def test_success_and_error_callbacks_are_fenced_by_request_and_current_login(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        self.assertIn("isCurrentProfileRequest(request)", activity)
        self.assertIn("mProfileDataCache.accepts(request,data.getUid())", activity)
        self.assertIn("if(!isCurrentProfileRequest(request))return", activity)
        self.assertIn("mProfileDataCache.retire(request)", activity)
        self.assertIn("task.cancel()", activity)
        self.assertLess(activity.index("mProfileRequest=null;//Retirebeforecancel()"), activity.index("task.cancel()"))

    def test_manual_refresh_and_successful_edit_invalidate_cache_but_cancel_does_not(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        self.assertIn("privatevoidrefresh(){refresh(true);}", activity)
        self.assertIn("caseR.id.item_refresh:refresh();", activity)
        self.assertIn("mProfileDataCache.invalidate(owner)", activity)
        self.assertIn("if(resultCode==Activity.RESULT_OK&&isSameLoginGeneration(editGeneration))", activity)
        self.assertIn("invalidateProfileDataAndRefresh()", activity)

    def test_observes_account_transitions_and_retires_requests_on_stop(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        accounts = compact(ACCOUNTS.read_text(encoding="utf-8"))
        self.assertIn("getActiveIndexLiveData().observeForever", accounts)
        self.assertIn("getUserListLiveData().observeForever", accounts)
        self.assertIn("mProfileAccounts.addListener", activity)
        self.assertIn("retireProfileRequest()", activity)
        self.assertIn("mProfileAccounts.removeListener", activity)

    def test_profile_store_is_shared_persistent_and_uses_only_the_reserved_cache_subtree(self):
        self.assertTrue(STORE.exists(), "owned-account profiles must survive process recreation")
        store = compact(STORE.read_text(encoding="utf-8"))
        self.assertIn('newFile(base,"own-profiles-v1")', store)
        self.assertIn("clearAllFiles((app==null?context:app).getCacheDir())", store)
        self.assertIn("publicstaticvoidclearAll(Contextcontext)", store)
        self.assertNotIn("getFilesDir()", store)
        self.assertNotIn("getExternalCacheDir()", store)
        cache = compact(CACHE.read_text(encoding="utf-8"))
        self.assertIn("ProfileCacheStore", cache)
        self.assertIn("saveIfEpoch", cache)
        self.assertIn("restorePersistent", cache)

    def test_both_classic_and_miuix_self_profile_flows_restore_and_persist(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        miuix = compact(MIUIX.read_text(encoding="utf-8"))
        self.assertIn("restorePersistent", activity)
        self.assertIn("ProfileCacheStore", miuix)
        self.assertIn("restorePersistent", miuix)
        self.assertIn("MiuixMyProfileCache", miuix)

    def test_cache_storage_excludes_credentials_and_contact_fields(self):
        store = compact(STORE.read_text(encoding="utf-8"))
        self.assertNotIn("getCid()", store)
        self.assertNotIn("getCookie", store)
        self.assertNotIn("getPhoneNumber", store)
        self.assertNotIn("getEmailAddress", store)
        self.assertNotIn("getIpLoc", store)
        self.assertNotIn("HttpResponse", store)
