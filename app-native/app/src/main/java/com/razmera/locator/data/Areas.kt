package com.razmera.locator.data

/**
 * Egyptian places used to *suggest* an area for a name. A suggestion is never treated as a
 * fact: he sees it as a chip he can tap, and it only becomes data when he saves it.
 */
object Areas {
    val CITIES = listOf(
        "القاهرة", "الجيزة", "الإسكندرية", "المنصورة", "طنطا", "أسيوط", "المنيا", "سوهاج",
        "الأقصر", "أسوان", "بورسعيد", "الإسماعيلية", "السويس", "دمياط", "الزقازيق",
        "بني سويف", "الفيوم", "شبين الكوم", "كفر الشيخ", "دمنهور", "٦ أكتوبر", "6 أكتوبر",
        "الشيخ زايد", "مدينة نصر", "المعادي", "حلوان", "شبرا", "فيصل", "الهرم", "المحلة",
        "المنوفية", "القليوبية", "الشرقية", "الدقهلية", "البحيرة", "الغربية", "كفر الدوار",
        "بنها", "العاشر من رمضان", "شرم الشيخ", "الغردقة", "مرسى مطروح", "العريش", "قنا",
        "إدفو", "ملوي", "أخميم", "دسوق", "زفتى", "بلبيس", "ميت غمر", "السيدة زينب",
        "شبرا الخيمة", "المرج", "عين شمس", "المطرية", "الزيتون", "حدائق القبة", "العباسية",
        "مصر الجديدة", "هليوبوليس", "شيراتون", "التجمع", "الرحاب", "مدينتي", "حدائق أكتوبر",
        "أوسيم", "البدرشين", "الصف", "العياط", "كرداسة", "أبو النمرس", "الوراق", "إمبابة",
        "بولاق", "الدقي", "المهندسين", "العجوزة", "الزمالك", "جاردن سيتي", "وسط البلد"
    )

    /** The longest place found in the name or the note; null when nothing matches. */
    fun suggest(name: String, note: String?): String? {
        val haystack = Arabic.fold(name + " " + (note ?: ""))
        return CITIES
            .filter { city -> haystack.contains(Arabic.fold(city)) }
            .maxByOrNull { it.length }
    }
}
