package com.meysam.divanemtiaz

/** Browsers cannot open the native room socket. BoardSetup explains this limitation. */
object BoardNetwork {
    fun panel(screen:Screen,start:()->Unit,join:()->Unit):android.view.View=screen.kit.vertical()
    fun hotspotPanel(screen:Screen):android.view.View = screen.kit.vertical()
    fun hotspotPermission(host:MainActivity,code:Int) {}
    fun resumeHotspot(host:MainActivity) {}
    fun hideHotspot(host:MainActivity) {}
    fun stopHotspot(host:MainActivity) {}
    internal fun sevens(host:MainActivity,m:SevenMatch?)=host.kit.toast("بازی چندگوشی ویژهٔ اندروید است")
    internal fun dolo(host:MainActivity,m:DoloMatch?)=host.kit.toast("بازی چندگوشی ویژهٔ اندروید است")
    internal fun hezar(host:MainActivity,m:HezarMatch?)=host.kit.toast("بازی چندگوشی ویژهٔ اندروید است")
    internal fun family(host:MainActivity,m:FamilyMatch?)=host.kit.toast("بازی چندگوشی ویژهٔ اندروید است")
    fun available() = false
    fun hostNard(host:MainActivity,game:NardGame)=host.kit.toast("میز چندگوشی ویژهٔ اندروید است")
    fun joinNard(host:MainActivity)=host.kit.toast("اتصال چندگوشی ویژهٔ اندروید است")
    fun hostTable(host:MainActivity,match:TableMatch) = host.kit.toast("میز چندگوشی به اتصال محلی اندروید نیاز دارد")
    fun joinTable(host:MainActivity,game:TableGame) = host.kit.toast("اتصال چندگوشی در اندروید در دسترس است")
    fun create(host: MainActivity, kind: BoardKind) = host.kit.toast("میزبانی ${kind.title} در اندروید در دسترس است")
    fun join(host: MainActivity, kind: BoardKind) = host.kit.toast("اتصال ${kind.title} در اندروید در دسترس است")
}
