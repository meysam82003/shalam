package com.meysam.divanemtiaz

import android.view.View

internal class SevenReportScreen(host:MainActivity,private val r:SevenResult):PlayScreen(host) {
    override fun build():View=scaffold("نتیجهٔ هفت‌خبیث","پایان مسابقه • "+kit.n(r.round)+" دور") {
        addView(sevenResult(r.roster,r.totals,r.out,r.last,r.winners),kit.spaced())
        val saved=runCatching { SevenBook(host.repo.store).read(r.id) }.getOrNull()
        if(saved!=null && saved.roster.mode!="manual")
            addView(kit.button("مرور حرکت‌ها",ButtonKind.SECONDARY,RoyalIcon.HISTORY) { host.push(SevenReviewScreen(host,saved)) })
        addView(kit.panel().apply {
            addView(kit.section("امتیازهای هر دور"))
            for((i,row) in r.ledger.withIndex()) {
                addView(kit.text("دور "+kit.n(i+1),TextStyle.BODY_BOLD,Royal.goldLight),kit.spaced(5))
                for((j,score) in row.withIndex()) addView(kit.horizontal().apply {
                    addView(kit.weight(kit.text(r.roster.names[j])))
                    addView(kit.text(kit.n(score),TextStyle.BODY_BOLD))
                })
            }
        })
    }
}
