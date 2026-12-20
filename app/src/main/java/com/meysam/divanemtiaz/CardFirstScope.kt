package com.meysam.divanemtiaz

/** Catalog only: retain older stored records, source, and owner policy keys. */
internal object CardFirstScope {
    const val nardApproved=false
    fun nardTest(host:MainActivity)=nardApproved || !AvatarImages.web &&
        host.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    fun advertisedFeature(key:String)= !key.startsWith("board.") && !key.startsWith("puzzle.") &&
        !key.startsWith("truth.") && key!="party.truth" &&
        (nardApproved || !key.startsWith("nard.") && key !in listOf("play.nard","referee.nard"))
}
