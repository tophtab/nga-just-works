package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

class ArticlePage : JavaBean {

    var listArticle: MutableList<Article>? = null
    var now: HashMap<String, String>? = null
    var list: ArrayList<HashMap<String, String>>? = null
    var page: HashMap<String, String>? = null
}
