package com.meysam.divanemtiaz

internal fun studioTemplates():List<GameDefinition>{
    val points=MetricDefinition()
    val error=MetricDefinition("خطا",min=0.0,role=RoleStat.ERROR)
    val penalty=MetricDefinition("جریمه",step=5.0,role=RoleStat.PENALTY)
    val lives=MetricDefinition("جان",3.0,-1.0,0.0,role=RoleStat.LIFE)
    val fail=RuleDefinition("پایان جان",ConditionGroup(0,TestOp.LE,0.0),action=Effect.OUT)
    val faults=RuleDefinition("سه خطا",ConditionGroup(1,a=3.0))
    val clock=RuleDefinition("اتمام فرصت",ConditionGroup(0,TestOp.LE,0.0),CheckAt.TIMEOUT)
    val last=RuleDefinition("کمترین امتیاز",ConditionGroup(scope=Window.LOW),CheckAt.ROUND,Effect.OUT)
    val race=GameDefinition("سقف ۵۰۰")
    val timed=GameDefinition("شمارش معکوس","تا پایان زمان یک امتیاز بگیر",rules=listOf(clock),stages=listOf(StageDefinition(seconds=60)),high=true,category="زمانی")
    val quiz=GameDefinition("پرسش و پاسخ","در پنج دور، سه خطا باخت است",metrics=listOf(points,error),rules=listOf(faults),
        high=true,stages=listOf(StageDefinition(rounds=5)),prompts=TemplateKind.QUIZ.examples,category="فکری")
    return listOf(race,
        GameDefinition("سه جان","با هر ضربه یک جان کم می‌شود",metrics=listOf(lives),rules=listOf(fail),high=true,policy=Policy.SURVIVE,category="بقا"),
        GameDefinition("خطا و جریمه","سه خطا یا بیست جریمه",metrics=listOf(points,error,penalty),rules=listOf(faults,RuleDefinition("حد جریمه",ConditionGroup(2,a=20.0)))),
        GameDefinition("آخرین بازمانده","حذف کم‌امتیازها در پایان دور",rules=listOf(last),policy=Policy.SURVIVE,high=true,category="بقا"),
        GameDefinition("سه مرحله","دو دور مقدماتی، دو دور میانی و فینال",high=true,rules=listOf(last.copy(stage=0)),
            stages=listOf(StageDefinition("مقدماتی",2),StageDefinition("میانی",2,carry=false),StageDefinition("فینال",1)),category="مرحله‌ای"),
        race.copy(name="رقابت تیم‌ها",description="جمع امتیاز اعضای هر تیم",players=2,mode=Subject.TEAM,metrics=listOf(points.copy(teamMode=Aggregate.SUM)),category="تیمی"),
        race.copy(name="امتیاز منفی",description="رسیدن به منفی صد",high=true,metrics=listOf(points.copy(step=-5.0)),rules=listOf(RuleDefinition("بدهی",ConditionGroup(0,TestOp.LE,-100.0)))),
        timed,quiz,
        race.copy(name="گردونهٔ شانس",description="قرعهٔ امتیاز از یک تا بیست",metrics=listOf(points.copy(step=20.0,formula=Scoring.RANDOM)),category="شانس"),
        timed.copy(name="مأموریت سریع",prompts=TemplateKind.WHEEL.examples),
        race.copy(name="امتیاز ترکیبی",description="سقف امتیاز یا سه خطا",metrics=listOf(points,error),rules=listOf(RuleDefinition("امتیاز یا خطا",ConditionGroup(join=Join.OR,children=listOf(ConditionGroup(),faults.condition))))),
        race.copy(name="قانون شانسی",description="یک سقف تصادفی هنگام انتخاب قالب",rules=listOf(RuleDefinition("سقف قرعه",ConditionGroup(a=(10..90).random()*5.0))),category="شانس"),
        GameDefinition("بازی دلخواه","قانون‌ها را خودت بساز",rules=emptyList(),category="شخصی"))
}

// A non-destructive scoring copy. Physical cards and grid moves still use their original runners.
internal fun Blueprint.toStudio()=GameDefinition(name,kind.guide,players,
    metrics=listOf(MetricDefinition(step=if(kind==TemplateKind.SCORE)1.0 else gain.toDouble(),factor=multiplier.toDouble()),
        MetricDefinition("جریمه",step=if(penalty==0)-1.0 else penalty.toDouble(),role=RoleStat.PENALTY)),
    rules=if(target==0)emptyList() else listOf(RuleDefinition("هدف",ConditionGroup(a=target.toDouble()),CheckAt.ROUND,Effect.WIN)),
    stages=listOf(StageDefinition(kind.title,rounds,seconds)),high=true,policy=if(extraRound)Policy.EXTRA else Policy.ALL,
    mode=if(kind==TemplateKind.TEAMS)Subject.TEAM else Subject.PLAYER,category=kind.title,prompts=items)
