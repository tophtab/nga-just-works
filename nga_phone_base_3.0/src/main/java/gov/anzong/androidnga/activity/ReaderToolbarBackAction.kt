package gov.anzong.androidnga.activity

import java.util.function.BooleanSupplier

/** Reader toolbar back keeps the dispatcher in charge of consuming page-local back. */
object ReaderToolbarBackAction {
    @JvmStatic
    fun dispatch(
        nativeSplitTransition: Boolean,
        sdk: Int,
        back: Runnable,
        isFinishing: BooleanSupplier,
        applyLegacyClose: Runnable,
    ) {
        back.run()
        // API 34+ already registers CLOSE in MiuixTransitions.apply(). On older
        // Android the one-shot OPEN override does not survive until finish().
        if (sdk < 34 && !nativeSplitTransition && isFinishing.asBoolean) {
            applyLegacyClose.run()
        }
    }
}
