from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java"
MIUIX = "gov/anzong/androidnga/ui/miuix/"


def source(relative: str) -> str:
    return (JAVA / relative).read_text(encoding="utf-8")


def compact(text: str) -> str:
    # Do not let comments satisfy a production wiring contract.
    text = re.sub(r"/\*.*?\*/|//[^\r\n]*", "", text, flags=re.S)
    return "".join(text.split())


class SettingsMiuixDialogsContractTest(unittest.TestCase):
    def test_image_domain_uses_one_round_indicator_for_presets_and_custom_input(self):
        ui = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        fragment = compact(source("sp/phone/ui/fragment/dialog/ImageDomainDialogFragment.java"))
        self.assertIn("request.setUriInput(true)", fragment)
        self.assertIn(".selectableGroup()", ui)
        self.assertIn("Checkbox(", ui)
        self.assertIn("ToggleableState(", ui)
        self.assertIn("onClick=null", ui)
        self.assertIn("Role.RadioButton", ui)
        self.assertIn("request.selectedOption==index", ui)
        self.assertIn("request.select(index,requestFocus=index==request.inputOption)", ui)
        self.assertIn("SettingsTextField(request,input,focus,Modifier.fillMaxWidth(),confirm)", ui)
        self.assertNotIn("Box(selection.size(48.dp)", ui)
        self.assertIn("if(request.selectedOption==request.inputOption)", ui)
        self.assertIn("DomainIndicator(selected,request.show)", ui)
        self.assertLess(ui.index("Text(title,"), ui.index("DomainIndicator(selected,request.show)"))
        self.assertIn("Arrangement.spacedBy(20.dp)", ui)
        self.assertIn("saveSelection(text,selected)", fragment)

    def test_non_domain_choices_keep_original_spacing(self):
        ui = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        self.assertIn("if(request.inlineInput){Text(title,", ui)
        self.assertIn("heightIn(min=if(request.inlineInput)52.dpelse48.dp)", ui)
        self.assertIn("else{Text(title,modifier=Modifier.weight(1f).padding(vertical=10.dp))Spacer(Modifier.width(12.dp))RadioButton(selected,null)", ui)
        self.assertIn("if(request.inlineInput)Arrangement.spacedBy(20.dp)elseArrangement.spacedBy(12.dp)", ui)

    def test_preference_host_owns_one_official_bottom_floating_surface(self):
        host = compact(source(MIUIX + "MiuixPreferenceHost.kt"))
        surface = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        self.assertIn("dialogRequest?.let{request->MiuixSettingsDialog(request)", host)
        self.assertEqual(surface.count("WindowDialog("), 1)
        for contract in ("largeScreen=false", "defaultWindowInsetsPadding=true",
                         "outsideMargin=DialogDefaults.outsideMargin", "onDismissFinished=onDismissFinished",
                         "onDismissRequest=request::dismiss", "maxWidth=640.dp"):
            self.assertIn(contract, surface)
        self.assertIn("heightIn(max=maxHeight)", surface)
        self.assertIn("weight(1f,fill=false)", surface)
        self.assertIn("verticalScroll(rememberScrollState())", surface)
        self.assertIn("TextButton(text=ok,onClick=confirm", surface)
        self.assertIn("fontScale>1.3f", surface)
        self.assertIn("overridefunonStop", host)
        self.assertIn("hosts.remove(fragment)", host)

    def test_edit_preferences_preserve_framework_values_and_custom_owners(self):
        host = compact(source(MIUIX + "MiuixPreferenceHost.kt"))
        screen = compact(source(MIUIX + "MiuixPreferenceScreen.kt"))
        bridge = compact(source(MIUIX + "MiuixPreferences.kt"))
        self.assertIn("preferenceisEditTextPreference&&!preference.hasCustomSettingsDialog()", host)
        self.assertIn("preference.callChangeListener(text)", host)
        self.assertIn("elsepreference.performClickCompat()", host)
        self.assertIn("!preference.isEnabled||!preference.isSelectable", host)
        self.assertIn("isMiuixHost(fragment.activity)", bridge)
        self.assertIn("WindowDropdownPreference(", screen)
        self.assertIn("isEditTextPreference->ArrowPreference(", screen)
        self.assertIn("newValue!=preference.value&&preference.callChangeListener(newValue)", screen)

    def test_ai_editors_keep_classic_fallback_and_live_domain_controllers(self):
        ai = compact(source("sp/phone/ui/fragment/SettingsAiFragment.java"))
        for contract in ("showSettingsDialog(", "isMiuixHost(requireActivity())",
                         "showMiuixFieldEditor(preference)", "showMiuixProfilePromptEditor()",
                         "showMiuixModelEditor()", "newAlertDialog.Builder", "AiModelEditorState",
                         "AiProfilePromptEditorState", "mMiuixDialog!=request||!request.getShow()",
                         "request.updateOptions(", "dismissSettingsDialog(this,request)"):
            self.assertIn(contract, ai)
        self.assertIn('secret?"":mEndpoint', ai)
        self.assertNotIn("rememberSaveable", ai)
        self.assertIn("if(!value.trim().isEmpty())", ai)
        self.assertNotIn("setText(mPendingApiKey", ai)

    def test_secret_field_is_masked_and_excluded_from_saved_and_capture_state(self):
        surface = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        host = compact(source(MIUIX + "MiuixPreferenceHost.kt"))
        for contract in ("TYPE_TEXT_VARIATION_PASSWORD", "PasswordTransformationMethod.getInstance()",
                         "IME_FLAG_NO_PERSONALIZED_LEARNING", "IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS",
                         "IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS", "isSaveEnabled=false",
                         "isSaveFromParentEnabled=false", "WindowManager.LayoutParams.FLAG_SECURE",
                         'secretInput[0]?.setText("")'):
            self.assertIn(contract, surface)
        self.assertIn("backgroundTintList=null", surface)
        self.assertIn("background=GradientDrawable()", surface)
        self.assertIn("colors.secondaryContainer.toArgb()", surface)
        self.assertIn("secureWasAlreadySet", host)
        self.assertIn("secureWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)", host)
        self.assertIn("if(!secureWasAlreadySet)secureWindow?.clearFlags", host)
        self.assertNotIn("rememberSaveable", surface)

    def test_lab_ua_uses_its_original_change_listener_and_empty_value_fallback(self):
        lab = compact(source("sp/phone/ui/fragment/SettingsLabFragment.java"))
        for contract in ("onDisplayPreferenceDialog(", "showSettingsDialog(",
                         "isMiuixHost(requireActivity())", "EXTRA_CUSTOM_DIALOG,true",
                         "input.callChangeListener(text)", "WebSettings.getDefaultUserAgent",
                         "RetrofitHelper.getInstance().setUserAgent(ua)", "preference.setText(ua)",
                         "super.onDisplayPreferenceDialog(preference)"):
            self.assertIn(contract, lab)

    def test_image_domain_is_one_child_route_with_inline_custom_input_and_validated_save(self):
        dialog = compact(source("sp/phone/ui/fragment/dialog/ImageDomainDialogFragment.java"))
        for contract in ("if(mMiuix)setShowsDialog(false)", "showSettingsDialog(this,request)",
                         "isMiuixHost(requireActivity())", "NgaImageHost.MODE_CUSTOM,true",
                         "sanitizeBaseUrlInput(custom)", "holder[0].setError(",
                         "saveSelection(text,selected)", "OnImageDomainSavedListener",
                         "publicvoidonDestroy(){dismissMiuixDialog();super.onDestroy();}",
                         "newAlertDialog.Builder"):
            self.assertIn(contract, dialog)
        self.assertEqual(dialog.count("PreferenceUtils.putData(PreferenceKey.KEY_IMAGE_DOMAIN_CUSTOM,custom)"), 1)
        self.assertEqual(dialog.count(".onImageDomainSaved()"), 1)
        surface = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        self.assertIn("request.inlineInput", surface)
        self.assertIn("request.selectedOption==request.inputOption", surface)

    def test_filled_text_fields_preserve_long_input_and_cursor_on_option_updates(self):
        surface = compact(source(MIUIX + "MiuixSettingsDialog.kt"))
        spec = compact(source(MIUIX + "MiuixSettingsDialogSpec.kt"))
        self.assertIn("TextField(state=input", surface)
        self.assertIn("remember(request.id){TextFieldState(request.session.text)}", surface)
        self.assertIn("TextFieldLineLimits.MultiLine(minHeightInLines=3,maxHeightInLines=8)", surface)
        self.assertIn("TextFieldLineLimits.SingleLine", surface)
        self.assertIn("onKeyboardAction=", surface)
        field = surface.split("privatefunSettingsTextField", 1)[1].split("privatefunSecretSettingsInput", 1)[0]
        self.assertIn("LaunchedEffect(request.focusRequest)", field)
        self.assertIn("focus.requestFocus()", field)
        update = spec.split("funupdateOptions", 1)[1].split("internalfunselect", 1)[0]
        self.assertNotIn("session.text=", update)
        self.assertNotIn("input.edit", update)
        self.assertIn("session.confirm()", spec)
        self.assertIn("session.cancel()", spec)


if __name__ == "__main__":
    unittest.main()
