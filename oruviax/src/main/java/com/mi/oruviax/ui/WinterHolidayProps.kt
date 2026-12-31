package com.mi.oruviax.ui

// Every prop has a solid contact edge at y = 24, including the clock feet and sleigh runners.
internal fun newYearProps(dark: Boolean): List<Ornament> = listOf(
    mini { // Tear-off calendar
        box(2, 5, 20, 19, 3, 0xFFEAF3FF, if (dark) 0xFF91AFD8 else 0xFF6A83AC)
        box(3, 7, 18, 15, 2, 0xFFFFFFFF, 0xFFFFF1DC)
        shape("M2 10 V7 Q2 4 5 4 H19 Q22 4 22 7 V10 Z", 0xFFFF7866, 0xFFD82F44)
        line("M7 2 V6 M17 2 V6", if (dark) 0xFFBDD7EF else 0xFF455C84, 2.5)
        shape("M8 14 L12 11.5 H14 V19 H16 V21 H8 V19 H11 V15 L9 16 Z", 0xFFC3223F)
    },
    mini { // Sparkling cider
        shape("M9 4 H15 V8 C15 11 19 10 19 15 V22 Q19 24 17 24 H7 Q5 24 5 22 V15 " +
            "C5 10 9 11 9 8 Z", if (dark) 0xFF66E0AF else 0xFF40CDA4, 0xFF076354)
        shape("M9 3 H15 V9 L12 11 L9 9 Z", 0xFFFFF59F, 0xFFE79721)
        box(8, 1, 8, 3, 1, 0xFFFFA244, 0xFFDE5025)
        line("M7 14 V20", 0x88C8FFED, 1.3)
        shape("M5 15 L19 12 V19 L5 22 Z", 0xFFFFFADE, 0xFFFFCF75)
        oval(10, 15, 4, 4, 0xFFFF784B, 0xFFC32A42)
    },
    mini { // Midnight alarm
        shape("M7 18 L3.5 24 H8 L11 19 M17 18 L20.5 24 H16 L13 19", 0xFFE28B28)
        oval(1, 1, 9, 7, 0xFFFFE972, 0xFFFF862A)
        oval(14, 1, 9, 7, 0xFFFFE972, 0xFFFF862A)
        oval(2, 2.5, 20, 20, if (dark) 0xFF91E2FF else 0xFF67C8FF, 0xFF425DCD)
        oval(4.3, 4.8, 15.4, 15.4, 0xFF17255D, 0xFF41549A)
        line("M12 6.5 V12.5 L9 9.3", 0xFFFFFFFF, 1.8)
        oval(10.4, 10.9, 3.2, 3.2, 0xFFFFCA48)
    },
    mini { // Strawberry cupcake
        shape("M3 12 H21 L18 24 H6 Z", 0xFF89DFFF, 0xFF4679F1)
        line("M8 15 L9 22 M12 15 V22 M16 15 L15 22", 0xA4FFFFFF, 1.2)
        shape("M2 12 Q1 8 6 8 Q7 4 12 5 Q19 5 19 9 Q24 10 22 14 Q20 17 16 14 " +
            "Q12 18 8 14 Q3 17 2 12 Z", 0xFFFFF0E7, 0xFFFF94AD)
        oval(8.5, 1, 7, 7, 0xFFFF716B, 0xFFD52B58)
        oval(10, 2, 2.5, 1.8, 0xFFFFDCCF)
    },
    mini { // Star trophy
        box(10, 13, 4, 8, 1, 0xFFFFE78F, 0xFFCA6B13)
        shape("M12 0 L15.3 6 L22.5 7.2 L17.4 12 L18.5 18.5 L12 15.3 L5.5 18.5 " +
            "L6.6 12 L1.5 7.2 L8.7 6 Z", if (dark) 0xFFFFF591 else 0xFFFFD74D, 0xFFFF8826)
        shape("M12 0 V10 L1.5 7.2 L8.7 6 Z", 0xFFFFED80)
        shape("M12 10 L22.5 7.2 L17.4 12 L18.5 18.5 Z", 0xFFE87516)
        box(4, 19, 16, 5, 1.4, 0xFF9A8AFB, 0xFF4D42A6)
        box(8, 20, 8, 2, .5, 0xFFFFDF73)
    },
)

internal fun halloweenProps(dark: Boolean): List<Ornament> = listOf(
    mini { // Witch's hat
        shape("M4 20 Q8 14 9 7 Q10 1 22 1 L16 6 Q16 12 21 20 Z",
            if (dark) 0xFFCC92FF else 0xFFAC7EFB, 0xFF573598)
        shape("M10 9 Q11 4 18 3 L14 6 L13 10 Z", 0x80F0D8FF)
        shape("M7 14 Q14 15 18 12 L20 16 Q15 19 5 18 Z", 0xFFFFAB32, 0xFFE34C23)
        box(11, 13, 5, 5, 1, 0xFFFFDB59)
        box(12.5, 14.5, 2, 2, .3, 0xFF512558)
        shape("M1 21 Q8 17 21 17 Q24 17 24 21 Q24 24 18 24 H6 Q0 24 1 21 Z",
            0xFF9563D6, if (dark) 0xFF693D9F else 0xFF41276F)
    },
    mini { // Toffee with pleated foil ends
        shape("M0 9 L8 13 V20 L3 24 H0 L1.5 17 L0 14 L1.5 13 Z " +
            "M24 9 L16 13 V20 L21 24 H24 L22.5 17 L24 14 L22.5 13 Z", 0xFFE086FF, 0xFF7F4FC8)
        shape("M0 14 L7 16 L1.5 17 Z M24 14 L17 16 L22.5 17 Z", 0xFF69357F)
        box(5, 9, 14, 15, 5, 0xFFFFE470, 0xFFFF7323)
        shape("M6 16 L12 9 H16 L6.5 20 Z M10 24 L19 14 V19 L14 24 Z", 0xFFFFF0BE)
    },
    mini { // Sheet ghost
        shape("M2 13 Q2 2 12 2 Q22 2 22 13 V22 Q22 24 20 24 H18 L15 21 L13 24 H11 " +
            "L8 21 L6 24 H4 Q2 24 2 22 Z", if (dark) 0xFFFFFFFF else 0xFFDCD7FF, 0xFF9A8EE2)
        oval(6, 10, 3.5, 5, 0xFF422B62)
        oval(14.5, 10, 3.5, 5, 0xFF422B62)
        oval(10.6, 15, 2.8, 3.6, 0xFF54397C)
        oval(3, 15, 4, 2, 0xFFFF92A4)
        oval(17, 15, 4, 2, 0xFFFF92A4)
    },
    mini { // Stoppered potion
        box(8, 1, 8, 5, 1, 0xFFF8C665, 0xFFAC5423)
        shape("M7 5 H17 V10 C23 14 24 22 17 24 H7 C0 22 1 14 7 10 Z",
            if (dark) 0xFFE1D9FF else 0xFFBAA6F1, 0xFF6342AB)
        shape("M5 15 Q8 13 12 15 Q16 17 19 14 Q23 21 16 22 H8 Q3 21 5 15 Z", 0xFFCDFA49, 0xFF38B966)
        box(6, 4, 12, 3, 1.4, 0xFFE3B7FC, 0xFF9757CA)
        oval(13, 17, 3.5, 3.5, 0xFFE3FF90)
        line("M9 8 V11 L6.5 14", 0xBFFFFFFF, 1.4)
    },
    mini { // Black cat
        line("M14 22 C23 23 23 15 20.5 15", if (dark) 0xFF9F87CB else 0xFF47335F, 2.8)
        shape("M6 13 Q2 19 5 24 H17 Q20 20 14 13 Z", 0xFF6D4C8C, if (dark) 0xFF716090 else 0xFF292238)
        box(5, 13, 11, 3, 1.5, 0xFFFF8C28)
        shape("M2 10 L2.5 1 L8 5 Q10.5 4 13 5 L18 1 L19 10 Q19 15 10.5 15 Q2 15 2 10 Z",
            if (dark) 0xFF9879BE else 0xFF595074, 0xFF252031)
        shape("M4 9 Q9 8 9 12 Q5 13 4 9 M17 9 Q12 8 12 12 Q16 13 17 9", 0xFFFFE866)
        oval(9.2, 15, 2.6, 2.6, 0xFFFFDA4D)
    },
)

internal fun solsticeProps(dark: Boolean): List<Ornament> = listOf(
    mini { // Sun rising between snowy peaks
        oval(9, 3, 13, 13, 0xFFFFE37A, 0xFFFF6446)
        shape("M5 24 L17 9 L24 21 V24 Z", 0xFFC3EBFF, 0xFF5386D8)
        shape("M0 22 L8 6 L20 24 H0 Z", if (dark) 0xFF9BDCEB else 0xFF5CAFC9, 0xFF2D6698)
        shape("M4 14 L8 6 L14 15 L10 13 L8 15 L7 12 Z M14 13 L17 9 L20 14 L17 12 Z", 0xFFF5FBFF)
    },
    mini { // Knitted mitten
        shape("M6 20 V14 Q0 8 3 7 Q5 6 8 10 V6 Q8 1 14 1 Q20 1 20 8 Q21 16 17 21 Z",
            0xFFFF8276, 0xFFBA274C)
        shape("M7 11 L10 13 L13 10 L16 13 L20 10 V13 L16 16 L13 13 L10 16 L7 14 Z", 0xFFFFCF98)
        box(5, 18, 14, 6, 2, 0xFFFFF9E8, if (dark) 0xFFD3DDFF else 0xFF98ACC8)
    },
    mini { // Snowman with a striped scarf
        shape("M4 20 Q4 12 12 12 Q20 12 20 20 Q20 24 16 24 H8 Q4 24 4 20 Z",
            0xFFFFFFFF, if (dark) 0xFFB2DAFF else 0xFF86ADE9)
        oval(5, 3, 14, 13, if (dark) 0xFFFFFFFF else 0xFFDBF1FF, 0xFFABCCF5)
        shape("M5 6 Q5 1 11 1 Q18 1 19 6 Z", 0xFF66D4ED, 0xFF4568C5)
        box(4, 5, 16, 2.4, 1, 0xFF4167B1)
        oval(8, 8.5, 2, 2.5, 0xFF2C345A)
        oval(14, 8.5, 2, 2.5, 0xFF2C345A)
        shape("M11 10.5 L17 12 L11 13 Z", 0xFFED6924)
        shape("M5 13 Q12 15 19 13 V16 L17 16.5 L19 21 L15 22 L14 17 Q8 17 5 16 Z", 0xFFFF6860, 0xFFBC254B)
        line("M15.5 19.5 L17.7 18.8", 0xFFFFE67D, 1.2)
        oval(9, 19, 2.5, 2.5, 0xFF486297)
    },
    mini { // Hot tea
        line("M16 10 H19 Q22.5 10 22.5 13.5 Q22.5 18 16 18", 0xFFCC5A3E, 2.8)
        shape("M1 8 H18 L17 20 Q16 24 13 24 H6 Q3 24 2 20 Z", 0xFFFFAE65, 0xFFD1473E)
        oval(1, 5.8, 17, 5, 0xFFFFDC99)
        oval(3, 7, 13, 3, 0xFF954622)
        line("M7 8 C9 5 4 5 7 2 M12 8 Q15 6 12 3", if (dark) 0xFFFFEBD1 else 0xFFBC8760, 1.5)
        line("M5 13 L5.8 19", 0x94FFF1C3, 1.8)
    },
    mini { // Plum blossom in celadon
        line("M12 14 L10 7 L5 5 M11 11 L16 7 L17 3 M15 8 L20 8",
            if (dark) 0xFFDF986B else 0xFF6E3B35, 1.6)
        oval(1, 2, 7, 7, 0xFFFF859E, 0xFFD61F48)
        oval(12.5, .2, 7, 6, 0xFFFF7995, 0xFFED2842)
        oval(17, 6, 6, 6, 0xFFFF7C92, 0xFFD6184F)
        oval(3.5, 4.5, 2, 2, 0xFFFFD66D)
        oval(15, 2, 2, 2, 0xFFFFE48C)
        shape("M8 12 H16 L15 15 C21 18 19 23 16 24 H8 C5 23 3 18 9 15 Z",
            if (dark) 0xFFAFF8E7 else 0xFF7AD6CB, 0xFF2C8196)
        box(7, 12, 10, 2, 1, 0xFF2E898D)
        oval(7.5, 17.5, 3, 4, 0xAAF3FFFF)
    },
)

internal fun christmasProps(dark: Boolean): List<Ornament> = listOf(
    mini { // Decorated fir
        box(9, 18, 6, 6, .8, 0xFF9C4E2E, 0xFFD78A45)
        shape("M12 6 L23 21 H1 Z", 0xFF319F69, 0xFF046046)
        shape("M12 4 L21 16 H3 Z", 0xFF70DA83, 0xFF098362)
        shape("M12 2 L19 11 H5 Z", if (dark) 0xFFB1E878 else 0xFF77D45A, 0xFF1E9969)
        shape("M12 0 L13.4 2.3 L16 2.8 L14 4.7 L14.5 7 L12 6 L9.5 7 L10 4.7 L8 2.8 L10.6 2.3 Z",
            0xFFFFF894, 0xFFFFA80F)
        oval(7.5, 9, 3.5, 3.5, 0xFFFFB874, 0xFFFF4B3B)
        oval(14, 12.8, 3.5, 3.5, 0xFFFFED89, 0xFFFFAA00)
        oval(7.5, 16.5, 3.5, 3.5, 0xFFFF8888, 0xFFDB264C)
    },
    mini { // Wrapped parcel
        line("M12 8 C0 8 4 0 8 2 Q11 3 12 8 Q13 3 16 2 C20 0 24 8 12 8",
            if (dark) 0xFFFFD862 else 0xFFE88112, 2.5)
        box(2.5, 9, 19, 15, 1.5, 0xFFF85561, 0xFFBD1544)
        box(1, 7, 22, 6, 1.5, 0xFFFF8076, 0xFFEC3142)
        box(10, 7, 4, 17, 0, 0xFFFFF3A0, 0xFFFFB92C)
    },
    mini { // Gingerbread
        shape("M8 10 C4 6 6 1 12 1 C18 1 20 6 16 10 C24 6 26 13 17 15 " +
            "L20 21 Q21 24 17 24 H15 L12 19 L9 24 H6 Q3 24 4 21 L7 15 " +
            "C0 13 0 7 8 10 Z", if (dark) 0xFFF4BD78 else 0xFFE99D55, 0xFFAA4A1E)
        oval(9, 4, 1.8, 2, 0xFF673228)
        oval(13.2, 4, 1.8, 2, 0xFF673228)
        line("M10 7.5 Q12 9.5 14 7.5 M5.8 19 L9 21 M15 21 L18.2 19", 0xFFFFF3D5, 1.3)
        box(9, 10.3, 6, 2.8, 1, 0xFFF03746)
        oval(10.8, 14.4, 2.4, 2.4, 0xFFFFEF9B)
    },
    mini { // Snow-covered cabin
        box(16, 3, 4, 10, .5, 0xFFAC3832)
        shape("M3 11 L12 3 L21 11 V24 H3 Z", 0xFFFF9665, 0xFFAD3B2E)
        shape("M0 12 L12 1 L24 12 L22 15 L12 6 L2 15 Z", 0xFF953846)
        shape("M0 11 L10 1 Q12 0 14 1 L24 11 Q23 15 20 12 L12 5 L4 12 Q1 15 0 11 Z",
            if (dark) 0xFFFFFFFF else 0xFFD5E9FF, 0xFF93B8E7)
        box(6, 14, 5, 6, .8, 0xFFFFFFBE, 0xFFFFAD24)
        shape("M13 24 V16 Q16 12 19 16 V24 Z", 0xFF753229)
        oval(16.8, 18.5, 1.6, 1.6, 0xFFFFD267)
        shape("M1 24 Q2 20 7 21 Q11 20 12 24 Z", 0xFFEAF7FF, 0xFFAAC6E8)
    },
    mini { // Sleigh
        line("M6 17 V22 M16 17 V22", if (dark) 0xFFFFCF65 else 0xFFC77725, 2)
        shape("M2 22 H18 Q22 22 22 18 H24 Q24 24 18 24 H2 Z", 0xFFFFE980, 0xFFCC7619)
        shape("M6 15 Q3 9 9 7 L8 4 H14 L13 7 Q19 8 17 15 Z", 0xFF9DEE82, 0xFF098369)
        shape("M1 7 Q8 6 8 13 Q14 17 22 10 Q21 19 16 19 H8 Q3 19 3 12 Z",
            0xFFFF6759, 0xFFB81440)
        line("M2 7 Q7 6 8 13 Q15 17 22 10", 0xFFFFD679, 1.8)
    },
)
