package com.meysam.divanemtiaz.fieldgames

internal val vasatiPreset = FieldPreset(
    "vasati-v1", "وسطی", "تیم وسط", "تیم بیرون",
    "در این شیوهٔ داوری، خروج بازیکن وسط یک امتیاز برای تیم بیرون و گرفتن توپ یک امتیاز برای تیم وسط است. بازگشت بازیکن جداگانه در گزارش می‌آید. جای تیم‌ها بعد از هر دور عوض می‌شود.",
    listOf(
        FieldDecision("out", "ثبت خروج بازیکن وسط", FieldRole.SECOND, 1, false),
        FieldDecision("catch", "ثبت گرفتن توپ توسط تیم وسط", FieldRole.FIRST, 1, false),
        FieldDecision("return", "ثبت بازگشت بازیکن وسط", FieldRole.FIRST, 0, false),
        FieldDecision("close", "ثبت پایان دور", FieldRole.NEITHER, 0, true)
    )
)
