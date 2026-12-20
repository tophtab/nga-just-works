package sp.phone.param

import android.os.Parcel
import android.os.Parcelable

/**
 * Created by Justwen on 2017/6/3.
 */
open class TopicListParam : Cloneable, Parcelable {

    var authorId: Int = 0

    var searchPost: Int = 0

    var favor: Int = 0

    var content: Int = 0

    var fid: Int = 0

    var key: String? = null

    var fidGroup: String? = null

    var author: String? = null

    var recommend: Int = 0

    var twentyfour: Int = 0

    var title: String? = null

    var stid: Int = 0

    var loadCache: Boolean = false

    var boardHead: String? = null

    constructor()

    protected constructor(parcel: Parcel) {
        authorId = parcel.readInt()
        searchPost = parcel.readInt()
        favor = parcel.readInt()
        content = parcel.readInt()
        fid = parcel.readInt()
        key = parcel.readString()
        fidGroup = parcel.readString()
        author = parcel.readString()
        recommend = parcel.readInt()
        twentyfour = parcel.readInt()
        title = parcel.readString()
        stid = parcel.readInt()
        loadCache = parcel.readInt() == 1
        boardHead = parcel.readString()
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(authorId)
        dest.writeInt(searchPost)
        dest.writeInt(favor)
        dest.writeInt(content)
        dest.writeInt(fid)
        dest.writeString(key)
        dest.writeString(fidGroup)
        dest.writeString(author)
        dest.writeInt(recommend)
        dest.writeInt(twentyfour)
        dest.writeString(title)
        dest.writeInt(stid)
        dest.writeInt(if (loadCache) 1 else 0)
        dest.writeString(boardHead)
    }

    override fun describeContents(): Int = 0

    public override fun clone(): Any = super.clone()

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<TopicListParam> = object : Parcelable.Creator<TopicListParam> {
            override fun createFromParcel(parcel: Parcel): TopicListParam = TopicListParam(parcel)

            override fun newArray(size: Int): Array<TopicListParam?> = arrayOfNulls(size)
        }
    }
}
