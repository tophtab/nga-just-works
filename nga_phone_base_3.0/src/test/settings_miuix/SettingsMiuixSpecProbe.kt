package sp.phone.ui.fragment

import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec

/** Real Compose-backed request state, exercised without creating an Android window. */
object SettingsMiuixSpecProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val models = AiModelEditorState()
        var generation = models.open("")
        check(models.modelsLoaded(generation, listOf("old-model", "new-model")))
        models.close()
        generation = models.open("old-model")
        check(models.modelsLoaded(generation, listOf("new-model")))
        // The current selection remains visible even though discovery no longer returns it.
        check(models.models == listOf("new-model", "old-model"))

        var confirmed = 0
        var cancelled = 0
        lateinit var request: MiuixSettingsDialogSpec
        request = MiuixSettingsDialogSpec("Model", "saved custom", "Hint", false, false,
            emptyList(), -1, -1, false, { text, selected ->
                confirmed++
                if (selected == request.inputOption) {
                    models.selectCustom()
                    models.setCustomModel(text)
                } else models.selectModel(request.options[selected])
                true
            }, Runnable { cancelled++ })
        request.updateOptions(models.models + "Custom", 1, 2, "")
        request.session.text = "  drafted\r\n第二行  "
        request.setOnOptionChange { selected ->
            if (selected == request.inputOption) models.selectCustom()
            else models.selectModel(request.options[selected])
        }
        request.select(2, false)
        check(models.models == listOf("new-model"))
        check(request.options == listOf("new-model", "old-model", "Custom"))
        check(request.inputOption == 2)
        val exact = "  exact custom\r\n\t尾部 😀  "
        check(request.accept(exact))
        check(models.model == exact)
        check(!request.show && request.session.text.isEmpty())
        check(!request.accept("second"))
        request.dismiss()
        check(confirmed == 1 && cancelled == 0)

        val saved = mutableListOf<Int>()
        val domains = MiuixSettingsDialogSpec("Image domain", "", "Address", false, false,
            listOf("Automatic", "Default", "Alternative", "Custom"), 0, 3, true,
            { _, index -> saved.add(index) }, Runnable { error("unexpected cancellation") })
        domains.uriInput = true
        for (index in listOf(1, 2, 3, 0, 3, 3)) {
            domains.select(index, index == domains.inputOption)
            check(domains.selectedOption == index && domains.session.selectedOption == index)
            check(saved.isEmpty())
        }
        check(domains.accept("https://example.invalid"))
        domains.select(1, false)
        check(saved == listOf(3) && !domains.accept("other"))

        val writes = mutableListOf<Pair<String, Int>>()
        var cancelledDomain = 0
        val editor = MiuixSettingsDialogSpec("Domain", "old", "", false, false,
            domains.options, 0, 3, true, { draft, option ->
                if (option == 3 && draft == "invalid") false else writes.add(draft to option)
            }, Runnable { cancelledDomain++ })
        editor.select(3, true)
        check(editor.focusRequest == 1 && !editor.accept("invalid"))
        editor.error = "Invalid address"
        editor.select(1, false)
        check(editor.show && editor.error.isEmpty() && editor.session.text == "invalid")
        editor.select(3, true)
        check(editor.focusRequest == 2 && writes.isEmpty())
        check(editor.accept("https://example.invalid") && writes.single().second == 3)
        editor.dismiss()
        check(!editor.accept("late") && cancelledDomain == 0)
        val cancel = MiuixSettingsDialogSpec("Domain", "saved", "", false, false,
            domains.options, 2, 3, true, { draft, option -> writes.add(draft to option) },
            Runnable { cancelledDomain++ })
        cancel.select(3, true)
        cancel.dismiss(); cancel.dismiss()
        check(!cancel.accept("late") && cancelledDomain == 1 && writes.size == 1)

        var cancelledDrafts = 0
        val prompt = MiuixSettingsDialogSpec("Prompt", "old", "", true, false,
            listOf("Preset", "Custom"), 1, 1, false, { _, _ -> false }, Runnable { cancelledDrafts++ })
        prompt.session.text = "Long\n".repeat(3000)
        val draft = prompt.session.text
        prompt.updateOptions(listOf("Preset", "Custom"), 1, 1, "Loading")
        check(prompt.session.text == draft)
        check(!prompt.accept(draft) && prompt.show)
        prompt.dismiss()
        prompt.dismiss()
        prompt.select(0, false)
        check(cancelledDrafts == 1 && !prompt.show && prompt.session.text.isEmpty())
        println("SettingsMiuixSpecProbe: all Compose state checks passed")
    }
}
