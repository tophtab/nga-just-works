package sp.phone.mvp.model.entity

import android.os.Parcel
import android.os.Parcelable
import androidx.core.os.ParcelCompat
import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.common.base.JavaBean

open class Board() : Parcelable, JavaBean {

    var fid: Int = 0

    var name: String? = null

    private var mStid: Int = 0

    open var stid: Int
        get() = mStid
        set(value) {
            mStid = value
        }

    var boardKey: BoardKey? = null
        private set

    var boardHead: String? = null

    open class BoardKey : Parcelable, JavaBean {

        @JvmField
        @field:JSONField(serialize = false, deserialize = false)
        internal var fid: Int = 0

        @JvmField
        @field:JSONField(serialize = false, deserialize = false)
        internal var stid: Int = 0

        constructor(fid: Int, stid: Int) {
            this.fid = fid
            this.stid = stid
        }

        protected constructor(parcel: Parcel) {
            fid = parcel.readInt()
            stid = parcel.readInt()
        }

        override fun equals(other: Any?): Boolean {
            return other is BoardKey &&
                ((fid != 0 && fid == other.fid) || (stid != 0 && stid == other.stid))
        }

        override fun hashCode(): Int = toString().hashCode()

        override fun describeContents(): Int = 0

        override fun writeToParcel(dest: Parcel, flags: Int) {
            dest.writeInt(fid)
            dest.writeInt(stid)
        }

        override fun toString(): String {
            return if (stid != 0) "stid=$stid" else "fid=$fid"
        }

        companion object {
            @JvmField
            val CREATOR: Parcelable.Creator<BoardKey> = object : Parcelable.Creator<BoardKey> {
                override fun createFromParcel(parcel: Parcel): BoardKey = BoardKey(parcel)

                override fun newArray(size: Int): Array<BoardKey?> = arrayOfNulls(size)
            }
        }
    }

    protected constructor(parcel: Parcel) : this() {
        fid = parcel.readInt()
        name = parcel.readString()
        mStid = parcel.readInt()
        boardKey = ParcelCompat.readParcelable(parcel, BoardKey::class.java.classLoader, BoardKey::class.java)
        boardHead = parcel.readString()
    }

    constructor(fid: Int, name: String?) : this(fid, 0, name)

    constructor(fid: Int, stid: Int, name: String?) : this() {
        this.fid = fid
        this.name = name
        this.mStid = stid
        this.boardKey = BoardKey(fid, stid)
    }

    constructor(boardKey: BoardKey, name: String?) : this() {
        this.fid = boardKey.fid
        this.name = name
        this.mStid = boardKey.stid
        this.boardKey = boardKey
    }

    @Deprecated("")
    fun fixBoardKey() {
        if (boardKey == null) {
            boardKey = BoardKey(fid, mStid)
        }
    }

    override fun equals(other: Any?): Boolean {
        return other is Board && boardKey?.equals(other.boardKey) == true
    }

    fun toUrlString(): String = boardKey!!.toString()

    override fun hashCode(): Int = if (fid != 0) fid else stid

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(fid)
        dest.writeString(name)
        dest.writeInt(mStid)
        dest.writeParcelable(boardKey, flags)
        dest.writeString(boardHead)
    }

    override fun toString(): String {
        return "Board{" +
            "mFid=$fid" +
            ", mName='$name'" +
            ", mStd=$mStid" +
            ", mBoardKey=$boardKey" +
            ", mBoardHead='$boardHead'" +
            '}'
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<Board> = object : Parcelable.Creator<Board> {
            override fun createFromParcel(parcel: Parcel): Board = Board(parcel)

            override fun newArray(size: Int): Array<Board?> = arrayOfNulls(size)
        }
    }
}
