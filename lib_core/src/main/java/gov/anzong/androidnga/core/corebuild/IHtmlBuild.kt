package gov.anzong.androidnga.core.corebuild

import gov.anzong.androidnga.core.data.HtmlData

interface IHtmlBuild {

    fun build(htmlData: HtmlData): CharSequence = ""

    fun build(htmlData: HtmlData, images: MutableList<String>?): CharSequence = build(htmlData)
}
