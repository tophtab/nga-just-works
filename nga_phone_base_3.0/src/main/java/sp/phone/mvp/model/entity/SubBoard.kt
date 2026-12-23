package sp.phone.mvp.model.entity

import android.os.Parcel
import android.os.Parcelable

/**
 * Created by Justwen on 2018/1/31.
 */
class SubBoard : Board, Parcelable {

    var tidStr: String? = null

    override var stid: Int = 0

    var type: Int = 0

    var isChecked: Boolean = true

    var description: String? = null

    var parentFidStr: String? = null

    constructor() : super()

    protected constructor(parcel: Parcel) : super(parcel) {
        tidStr = parcel.readString()
        stid = parcel.readInt()
        type = parcel.readInt()
        isChecked = parcel.readByte().toInt() != 0
        description = parcel.readString()
        parentFidStr = parcel.readString()
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        super.writeToParcel(dest, flags)
        dest.writeString(tidStr)
        dest.writeInt(stid)
        dest.writeInt(type)
        dest.writeByte(if (isChecked) 1 else 0)
        dest.writeString(description)
        dest.writeString(parentFidStr)
    }

    override fun describeContents(): Int = 0

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<SubBoard> = object : Parcelable.Creator<SubBoard> {
            override fun createFromParcel(parcel: Parcel): SubBoard = SubBoard(parcel)

            override fun newArray(size: Int): Array<SubBoard?> = arrayOfNulls(size)
        }
    }
}
