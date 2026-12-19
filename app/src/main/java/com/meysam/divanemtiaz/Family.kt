package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Words authored for the offline game. A dictionary miss always goes to review. */
internal object FamilyLexicon {
    val entries=linkedMapOf(
        "اسم" to "آرش آوا امیر امید احسان الهام الناز باران بهزاد بهروز بهار بهنام پریسا پروانه پویان پیام ترانه تینا جمشید جواد حامد حسین حسن حمید خاطره داریوش دنیا رها رضا ریحانه زهرا زهره سارا سامان سحر سمیرا سینا سپهر شهاب شیرین شهرام صبا طاها لیلا عادله علی علیرضا غزل فاطمه فرهاد کامران کامیار کیان گلناز گیتی لاله میثم محمد محسن مریم مهسا مهران میلاد نازنین ندا نسترن نوید وحید ویدا هادی هستی یاسمن یوسف",
        "فامیل" to "احمدی اکبری امیری ابراهیمی بابایی بهرامی پورمحمدی پارسا توکلی تهرانی جعفری حسینی حیدری خالقی داوری رضایی رحیمی رستمی زارعی سعیدی سلیمانی شریفی صالحی طاهری عباسی عزیزی فراهانی قاسمی کریمی کاظمی گودرزی لطفی میرزایی محمدی موسوی مرادی منصوری نظری نوری هاشمی یوسفی",
        "شهر" to "اهواز آبادان اصفهان اراک ارومیه اردبیل ایلام اندیمشک بوشهر بهبهان بابل بندرعباس بیرجند پاکدشت تهران تبریز تربت‌جام تنکابن جهرم چابهار خرم‌آباد خرمشهر دزفول دامغان رشت رامسر رفسنجان زابل زنجان زاهدان ساری سنندج سمنان سبزوار شیراز شوش شهرکرد شاهرود شوشتر طبس قم قزوین کاشان کرج کرمان کرمانشاه کیش گرگان لاهیجان مشهد مراغه مهاباد ملایر نیشابور همدان یزد یاسوج",
        "کشور" to "ایران ارمنستان آلمان افغانستان اتریش ایتالیا اسپانیا استرالیا ایرلند اندونزی امارات برزیل بلژیک بحرین پاکستان پرتغال پرو ترکیه تاجیکستان تایلند چین ژاپن دانمارک روسیه رومانی سودان سوریه سوئد سوئیس شیلی صربستان عراق عربستان عمان فرانسه فنلاند قطر قزاقستان کانادا کویت کنیا گرجستان لبنان مصر مکزیک مراکش مجارستان نروژ هلند هند یونان یمن",
        "غذا" to "آش املت آبگوشت باقالی‌پلو برنج پیتزا پلو ته‌چین جوجه‌کباب چلوکباب حلیم خورشت دلمه دیزی رشته‌پلو زرشک‌پلو سبزی‌پلو سوپ سمبوسه شامی شله‌زرد عدسی عدس‌پلو فلافل فسنجان قیمه قورمه‌سبزی کباب کوکو کتلت کشک‌بادمجان لازانیا ماکارونی ماهی مرغ نان همبرگر یتیمچه",
        "میوه" to "آلو آلبالو آناناس انار انبه انجیر انگور به پرتقال پاپایا تمشک توت توت‌فرنگی خرما خربزه خیار خرمالو زردآلو زیتون سیب سنجد شلیل شاتوت طالبی کیوی گلابی گیلاس لیمو موز نارنگی نارگیل هلو هندوانه",
        "حیوان" to "آهو اسب اردک الاغ ببر بز پلنگ پروانه پرستو تمساح جوجه جغد جوجه‌تیغی شتر شیر شغال شترمرغ خرگوش خرس خروس خرچنگ دلفین روباه زرافه زنبور سگ سنجاب سوسک طوطی عقاب فیل قورباغه قو کبوتر کوسه گاو گربه گرگ گوسفند لک‌لک مار ماهی مرغ میمون مورچه موش نهنگ هدهد یوزپلنگ",
        "اشیا" to "آینه اتو بشقاب بالش پنجره پتو پرده تلویزیون تلفن جارو چاقو چراغ چکش خودکار دفتر در رادیو ساعت سطل سوزن شانه شمع صندلی عینک فنجان قابلمه قاشق قیچی کتاب کلید کیف کشو گلدان لیوان لامپ مداد میز مبل ناخن‌گیر یخچال",
        "رنگ" to "آبی ارغوانی بنفش بژ توسی خاکستری زرد زرشکی سبز سفید سرخ سیاه سورمه‌ای صورتی طلایی عنابی فیروزه‌ای قرمز قهوه‌ای کرم گلبهی لاجوردی لیمویی مشکی نارنجی نقره‌ای یاسی",
        "شغل" to "آشپز آموزگار آهنگر بنا پزشک پرستار پلیس تاجر جراح خیاط خلبان دامپزشک راننده روزنامه‌نگار سرباز شاعر صراف عکاس فروشنده قاضی کشاورز کارگر معلم مهندس مکانیک نجار نویسنده وکیل",
        "پوشاک" to "بارانی پالتو پیراهن تاپ جوراب جلیقه دامن دستکش روسری شال شلوار عبا کت کاپشن کلاه کفش مانتو مقنعه",
        "گل و گیاه" to "آفتابگردان ارکیده بابونه بنفشه پونه پیچک حسن‌یوسف رز ریحان زنبق سنبل شمعدانی شب‌بو کاج کاکتوس گلایل لاله مریم میخک نرگس نعناع یاس",
        "ورزش" to "اسکی بسکتبال بدمینتون بوکس پرش تکواندو تنیس جودو دوچرخه‌سواری دو شنا شطرنج طناب‌زنی فوتبال فوتسال قایقرانی کاراته کشتی گلف والیبال هندبال یوگا",
        "خودرو" to "آریا بنز پراید پژو پیکان تارا تیبا تویوتا دنا رانا رنو زانتیا ساینا سمند شاهین فراری کیا مزدا نیسان هیوندای"
    )
    val categories=entries.keys.toList()
    const val letters="اآبپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"
    fun key(text:String,merge:Boolean)=text.replace('ى','ی').replace('ي','ی').replace('ك','ک')
        .replace('أ','ا').replace('إ','ا').replace('آ',if(merge) 'ا' else 'آ')
        .filterNot { it.isWhitespace() || it in '\u200b'..'\u200f' || it in '\u064b'..'\u065f' || it=='ـ' || it=='\u0670' }
    private val dictionary=entries.mapValues { (_,line) -> line.split(" ").map { key(it,false) } }
    fun similar(a:String,b:String):Boolean {
        if(a==b || minOf(a.length,b.length)<3 || kotlin.math.abs(a.length-b.length)>1) return false
        if(a.length>b.length) return similar(b,a)
        val i=a.indices.firstOrNull { a[it]!=b[it] }?:return true
        return a.substring(i+if(a.length==b.length) 1 else 0)==b.substring(i+1)
    }
    fun check(category:String,word:String,letter:Char,merge:Boolean):String {
        val n=key(word,merge)
        if(n.isBlank()) return "خالی"
        if(!n.startsWith(key(letter.toString(),merge))) return "حرف نادرست"
        val words=dictionary[category].orEmpty()
        if(words.any { key(it,merge)==n }) return "بانک واژه"
        val near=words.firstOrNull { similar(n,key(it,merge)) }
        return if(near==null) "نیاز به داوری" else "شاید $near"
    }
}

internal data class FamilyRules(val categories:List<String>,val names:List<String>,val seconds:Int=90,
    val rounds:Int=3,val minimum:Int=1,val merge:Boolean=true,val easy:Boolean=true,val teams:Boolean=false,
    val scores:List<Int> = listOf(10,5,20,0),val avatars:List<Int> = List(names.size) { 10001+it }) {
    init {
        require(categories.size in 1..10 && categories.all { it.isNotBlank() && it.length<=18 })
        require(categories.map { FamilyLexicon.key(it,true) }.distinct().size==categories.size)
        require(names.size in 1..8 && names.distinct().size==names.size && names.all { it.isNotBlank() && it.length<=20 })
        require(avatars.size==names.size && seconds in 10..600 && rounds in 1..30 && minimum in 1..categories.size)
        require(scores.size==4 && scores.all { it in 0..100 })
        require(!teams || names.size>=4 && names.size%2==0)
    }
    val alphabet get()=FamilyLexicon.letters.filterNot { merge && it=='آ' || easy && it in "ثذژضظغ" }
    fun encode()=JSONObject().put("c",JSONArray(categories)).put("n",JSONArray(names)).put("s",seconds).put("r",rounds)
        .put("m",minimum).put("a",merge).put("e",easy).put("t",teams).put("p",JSONArray(scores)).put("v",JSONArray(avatars))
    companion object {
        fun read(o:JSONObject)=FamilyRules(o.getJSONArray("c").words(),o.getJSONArray("n").words(),o.getInt("s"),o.getInt("r"),
            o.getInt("m"),o.getBoolean("a"),o.getBoolean("e"),o.getBoolean("t"),o.getJSONArray("p").points(),o.getJSONArray("v").points())
    }
}
internal fun JSONArray.words()=List(length()) { getString(it) }
internal fun JSONArray.points()=List(length()) { getInt(it) }

internal class FamilyJudge(val rules:FamilyRules,val letter:Char,val sheets:List<List<String>>) {
    val size=rules.categories.size
    init {
        require(letter in rules.alphabet && sheets.size==rules.names.size)
        require(sheets.all { it.size==size && it.all { w-> w.length<=24 } })
    }
    val cells=0 until size*sheets.size
    fun word(cell:Int)=sheets[cell/size][cell%size]
    val notes=cells.map { FamilyLexicon.check(rules.categories[it%size],word(it),letter,rules.merge) }
    private val verdict=mutableMapOf<Int,Boolean>()
    private val votes=mutableMapOf<Int,MutableMap<Int,Boolean>>()
    private val reasons=mutableMapOf<Int,String>()
    var closed=false
        private set
    fun challenge(cell:Int) {
        require(!closed && cell in cells && cell !in votes && notes[cell]!="خالی")
        verdict.remove(cell)
        reasons.remove(cell)
        votes[cell]=mutableMapOf()
    }
    fun vote(cell:Int,seat:Int,yes:Boolean) {
        val box=requireNotNull(votes[cell])
        require(!closed && seat in sheets.indices && seat!=cell/size && seat !in box && cell !in verdict)
        box[seat]=yes
        if(box.size==sheets.size-1) {
            val count=box.values.count { it }
            if(count*2!=box.size) rule(cell,count*2>box.size,"رأی جمع $count از ${box.size}")
        }
    }
    fun voted(cell:Int,seat:Int)=votes[cell]?.containsKey(seat)==true
    fun disputed(cell:Int)=cell in votes
    fun rule(cell:Int,valid:Boolean,reason:String) {
        require(!closed && cell in cells && notes[cell]!="خالی" && reason.isNotBlank() && reason.length<=80)
        verdict[cell]=valid
        reasons[cell]=reason
    }
    fun reason(cell:Int)=reasons[cell]?:if(cell in votes) "اعتراض در انتظار رأی یا داور" else notes[cell]
    fun accepted(cell:Int):Boolean?=verdict[cell]?:if(cell in votes) null else when(notes[cell]) {
        "خالی","حرف نادرست"->false
        "بانک واژه"->true
        else->null
    }
    fun scores():List<Int> {
        require(cells.none { accepted(it)==null })
        return sheets.indices.map { seat ->
            (0 until size).sumOf { j ->
                val cell=seat*size+j
                val other=sheets.indices.map { it*size+j }.filter { accepted(it)==true }
                val same=other.count { FamilyLexicon.key(word(it),rules.merge)==FamilyLexicon.key(word(cell),rules.merge) }
                rules.scores[when { accepted(cell)!=true -> 3; other.size==1 -> 2; same>=2 -> 1; else -> 0 }]
            }
        }
    }
    /** Local only. Votes are replayed through vote() so an owner's vote or a duplicate cannot be restored. */
    fun checkpoint(cell:Int):JSONObject {
        require(!closed && cell in cells)
        val changes=JSONArray()
        for(i in cells) {
            if(i !in votes && i !in verdict) continue
            val change=JSONObject().put("i",i)
            votes[i]?.let { box ->
                change.put("votes",JSONArray().apply {
                    box.forEach { (seat,yes) -> put(JSONObject().put("seat",seat).put("yes",yes)) }
                })
            }
            verdict[i]?.let { change.put("ok",it).put("reason",reasons.getValue(i)) }
            changes.put(change)
        }
        return JSONObject().put("cell",cell).put("changes",changes)
    }
    fun restore(o:JSONObject):Int {
        require(!closed && votes.isEmpty() && verdict.isEmpty())
        val focus=o.getInt("cell")
        val changes=o.getJSONArray("changes")
        require(focus in cells && changes.length()<=cells.count())
        val replay=FamilyJudge(rules,letter,sheets)
        val seen=mutableSetOf<Int>()
        repeat(changes.length()) { n ->
            val change=changes.getJSONObject(n)
            val i=change.getInt("i")
            require(seen.add(i) && (change.has("votes") || change.has("ok")))
            if(change.has("votes")) {
                replay.challenge(i)
                val box=change.getJSONArray("votes")
                require(box.length()<sheets.size)
                repeat(box.length()) { k ->
                    val ballot=box.getJSONObject(k)
                    replay.vote(i,ballot.getInt("seat"),ballot.getBoolean("yes"))
                }
            }
            if(change.has("ok")) replay.rule(i,change.getBoolean("ok"),change.getString("reason"))
        }
        votes.putAll(replay.votes)
        verdict.putAll(replay.verdict)
        reasons.putAll(replay.reasons)
        return focus
    }
    fun finish():List<Int> {
        require(!closed)
        return scores().also { closed=true }
    }
}

internal data class FamilyResult(val letter:Char,val points:List<Int>,val reasons:List<String>)
internal class FamilyMatch(val rules:FamilyRules,val mode:String,val id:String=java.util.UUID.randomUUID().toString()) {
    private val played=mutableListOf<FamilyResult>()
    val history get()=played.toList()
    val round get()=played.size+1
    val complete get()=played.size==rules.rounds
    val totals get()=rules.names.indices.map { seat -> played.sumOf { it.points[seat] } }
    val teamScores get()=listOf(0,1).map { side-> totals.filterIndexed { i,_ -> i%2==side }.sum() }
    init {
        require(mode in listOf("تمرین","کاغذی","شبکه") && id.length==36 && id.all { it in "0123456789abcdef-" })
        require(mode!="تمرین" || rules.names.size==1)
    }
    fun available():String {
        val alphabet=rules.alphabet
        val used=played.takeLast(played.size%alphabet.length).map { it.letter }
        return alphabet.filterNot { it in used }
    }
    fun draw(random:Random=Random.Default)=available().random(random)
    fun record(rev:Int,letter:Char,points:List<Int>,reasons:List<String> = emptyList()) {
        require(!complete && round==rev && letter in available() && points.size==rules.names.size && points.all { it in 0..10000 })
        require(reasons.size<=rules.names.size*rules.categories.size && reasons.all { it.length<=100 })
        played.add(FamilyResult(letter,points.toList(),reasons.toList()))
    }
    fun encode()=JSONObject().put("id",id).put("mode",mode).put("rules",rules.encode()).put("rounds",JSONArray().apply {
        played.forEach { put(JSONObject().put("l",it.letter.toString()).put("p",JSONArray(it.points)).put("r",JSONArray(it.reasons))) }
    }).toString()
    companion object {
        fun decode(s:String):FamilyMatch {
            val o=JSONObject(s)
            val m=FamilyMatch(FamilyRules.read(o.getJSONObject("rules")),o.getString("mode"),o.getString("id"))
            val rounds=o.getJSONArray("rounds")
            repeat(rounds.length()) { i ->
                val r=rounds.getJSONObject(i)
                m.record(i+1,r.getString("l").single(),r.getJSONArray("p").points(),r.getJSONArray("r").words())
            }
            return m
        }
    }
}

/** Only adjudicated scores and decisions are exportable. Live drafts never enter game backups. */
internal class FamilyBook(private val store:KeyValueStore) {
    val ids get()=JSONArray(store.get("family_ids")?:"[]").words()
    fun read(id:String)=FamilyMatch.decode(requireNotNull(store.get("family_"+id)))
    fun time(id:String)=store.get("family_at_"+id)?.toLongOrNull()?:0L
    fun save(m:FamilyMatch) {
        store.write(mapOf("family_"+m.id to m.encode(),"family_at_"+m.id to System.currentTimeMillis().toString(),
            "family_ids" to JSONArray((listOf(m.id)+ids).distinct()).toString()))
    }
    fun backup()=JSONArray().apply { ids.forEach { put(JSONObject().put("at",time(it)).put("match",read(it).encode())) } }
    fun merge(data:JSONArray):Map<String,String?> {
        val all=ids.toMutableSet()
        val out=mutableMapOf<String,String?>()
        repeat(data.length()) { i ->
            val o=data.getJSONObject(i)
            val m=FamilyMatch.decode(o.getString("match"))
            if(all.add(m.id)) {
                out["family_"+m.id]=m.encode()
                out["family_at_"+m.id]=o.getLong("at").toString()
            }
        }
        out["family_ids"]=JSONArray(all.toList()).toString()
        return out
    }
}
