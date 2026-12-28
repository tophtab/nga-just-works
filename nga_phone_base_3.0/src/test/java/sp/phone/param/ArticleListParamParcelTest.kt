package sp.phone.param

import android.os.Parcel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArticleListParamParcelTest {
    @Test fun fullThreadFocusPidSurvivesTheActivityParcelableHandoff() {
        val source = ArticleListParam().apply {
            tid = 100001
            page = 7
            focusPid = 50120
        }
        val parcel = Parcel.obtain()
        try {
            source.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val restored = ArticleListParam.CREATOR.createFromParcel(parcel)
            assertEquals(50120, restored.focusPid)
            assertEquals(source, restored)
        } finally {
            parcel.recycle()
        }
    }
}
