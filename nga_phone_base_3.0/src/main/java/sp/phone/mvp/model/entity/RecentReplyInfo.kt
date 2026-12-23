package sp.phone.mvp.model.entity

import android.os.Parcel
import android.os.Parcelable

/**
 * Created by Justwen on 2018/3/10.
 */
class RecentReplyInfo : NotificationInfo, Parcelable {

    val title: String?

    val pidStr: String?

    val tidStr: String?

    constructor(
        type: Int,
        userName: String?,
        title: String?,
        pidStr: String?,
        tidStr: String?,
    ) : super(type, userName) {
        this.title = title
        this.pidStr = pidStr
        this.tidStr = tidStr
    }

    protected constructor(parcel: Parcel) : super(parcel) {
        title = parcel.readString()
        pidStr = parcel.readString()
        tidStr = parcel.readString()
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        super.writeToParcel(dest, flags)
        dest.writeString(title)
        dest.writeString(pidStr)
        dest.writeString(tidStr)
    }

    override fun describeContents(): Int = 0

    override fun equals(other: Any?): Boolean {
        return other is RecentReplyInfo && pidStr == other.pidStr
    }

    override fun hashCode(): Int = pidStr?.hashCode() ?: 0

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<RecentReplyInfo> =
            object : Parcelable.Creator<RecentReplyInfo> {
                override fun createFromParcel(parcel: Parcel): RecentReplyInfo =
                    RecentReplyInfo(parcel)

                override fun newArray(size: Int): Array<RecentReplyInfo?> = arrayOfNulls(size)
            }
    }
}
