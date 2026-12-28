package sp.phone.param

import android.os.Parcel
import android.os.Parcelable

/**
 * Created by Justwen on 2017/7/9.
 */
open class ArticleListParam : Parcelable, Cloneable {

    var pid: Int = 0

    var tid: Int = 0

    var authorId: Int = 0

    var page: Int = 0

    var searchPost: Int = 0

    var title: String? = null

    var content: String? = null

    var topicInfo: String? = null

    var loadCache: Boolean = false

    var readerGeneration: Long = 0L

    var cacheOwner: String? = null

    var cacheLayoutId: String? = null

    /** Scroll target in a full thread; unlike [pid], this does not turn the request into a lookup. */
    var focusPid: Int = 0

    constructor()

    protected constructor(parcel: Parcel) {
        pid = parcel.readInt()
        tid = parcel.readInt()
        authorId = parcel.readInt()
        page = parcel.readInt()
        searchPost = parcel.readInt()
        title = parcel.readString()
        content = parcel.readString()
        topicInfo = parcel.readString()
        loadCache = parcel.readInt() == 1
        readerGeneration = parcel.readLong()
        cacheOwner = parcel.readString()
        cacheLayoutId = parcel.readString()
        focusPid = parcel.readInt()
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(pid)
        dest.writeInt(tid)
        dest.writeInt(authorId)
        dest.writeInt(page)
        dest.writeInt(searchPost)
        dest.writeString(title)
        dest.writeString(content)
        dest.writeString(topicInfo)
        dest.writeInt(if (loadCache) 1 else 0)
        dest.writeLong(readerGeneration)
        dest.writeString(cacheOwner)
        dest.writeString(cacheLayoutId)
        dest.writeInt(focusPid)
    }

    override fun describeContents(): Int = 0

    override fun equals(other: Any?): Boolean {
        if (other is ArticleListParam) {
            return pid == other.pid &&
                tid == other.tid &&
                authorId == other.authorId &&
                page == other.page &&
                content == other.content &&
                searchPost == other.searchPost &&
                focusPid == other.focusPid
        }
        return false
    }

    override fun hashCode(): Int {
        var result = pid
        result = 31 * result + tid
        result = 31 * result + authorId
        result = 31 * result + page
        result = 31 * result + (content?.hashCode() ?: 0)
        result = 31 * result + searchPost
        result = 31 * result + focusPid
        return result
    }

    public override fun clone(): Any = super.clone()

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<ArticleListParam> =
            object : Parcelable.Creator<ArticleListParam> {
                override fun createFromParcel(parcel: Parcel): ArticleListParam =
                    ArticleListParam(parcel)

                override fun newArray(size: Int): Array<ArticleListParam?> =
                    arrayOfNulls(size)
            }
    }
}
