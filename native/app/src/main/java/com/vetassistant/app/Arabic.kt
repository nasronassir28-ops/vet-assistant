package com.vetassistant.app

/** تطبيع النص العربي/الفرنسي للبحث: إزالة التشكيل وتوحيد الألف والياء والتاء المربوطة وتصغير الحروف. */
fun norm(s: String): String {
    val sb = StringBuilder(s.length)
    for (c in s.lowercase().trim()) {
        when (c) {
            in 'ً'..'ٟ', 'ـ', 'ٰ' -> {}
            'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
            'ى' -> sb.append('ي')
            'ة' -> sb.append('ه')
            'ؤ' -> sb.append('و')
            'ئ' -> sb.append('ي')
            in '٠'..'٩' -> sb.append('0' + (c - '٠'))
            in '۰'..'۹' -> sb.append('0' + (c - '۰'))
            else -> sb.append(c)
        }
    }
    return sb.toString().replace(Regex("\\s+"), " ")
}
