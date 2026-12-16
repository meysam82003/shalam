package com.meysam.divanemtiaz

/** Browsers cannot open the native room socket. BoardSetup explains this limitation. */
object BoardNetwork {
    fun available() = false
    fun hostTable(host:MainActivity,match:TableMatch) = host.kit.toast("میز چندگوشی به اتصال محلی اندروید نیاز دارد")
    fun joinTable(host:MainActivity,game:TableGame) = host.kit.toast("اتصال چندگوشی در اندروید در دسترس است")
    fun create(host: MainActivity, kind: BoardKind) = host.kit.toast("میزبانی ${kind.title} در اندروید در دسترس است")
    fun join(host: MainActivity, kind: BoardKind) = host.kit.toast("اتصال ${kind.title} در اندروید در دسترس است")
}
