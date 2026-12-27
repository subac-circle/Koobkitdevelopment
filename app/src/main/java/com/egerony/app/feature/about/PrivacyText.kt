package com.egerony.app.feature.about

/** Privacy policy text (generated together with docs/privacy-policy.html; edit both). */
object PrivacyText {
    const val UPDATED = "2026-12-19"
    val INTRO = "KoobKit waa app lagu abaabulo, lagu ciyaaro lagana daawado tartamo. Boggani wuxuu sharxayaa xogta aan ururino iyo sida aan u isticmaalno."
    val SECTIONS: List<Pair<String, List<String>>> = listOf(
        "Kuwa aan ku ururino" to listOf(
            "Akoonka: email-kaaga, magacaaga, username-kaaga, lambarka KoobKit ID-gaaga, sawirka profile-ka (haddii aad dhigto) iyo lambarka taleefanka (haddii aad gashid).",
            "Isticmaalka app-ka: tartamada aad abaabushay ama ku biirtay, natiijooyinka kulamada, raacitaanka (follows) iyo ciyaaraha aad ku darsatay (account-ka ciyaarta).",
            "Chat-ka iyo Status-ka: fariimaha, sawirada, codadka iyo faylasha aad dirto ama dhigto, iyo xogta ku saabsan kuwa aad xidhay ama soo sheegtay.",
            "Live iyo wicitaan: marka aad daawato ama ku jirto LIVE ama wicitaan, kamarada iyo makarafoonka waxaa la isticmaalaa kaliya marka aad ogolaato. Xogta cod/muuqaal waxaa maamula adeegga LiveKit.",
            "Ogeysiisyada: aqoonsiga qalabkaaga (push token) si aan kuugu soo diri karno ogeysiisyada.",
            "Waxaan sidoo kale xafidnaa diiwaan farsamo oo kooban oo ku saabsan khaladaadka app-ka. Diiwaankaas wuxuu ku hadhaa taleefankaaga."
        ),
        "Sababta aan u isticmaalno" to listOf(
            "Si aad u galiso akoonkaaga, u abuurto ama ugu biirto tartamo, u sheekaysato dadka kale, una daawato LIVE.",
            "Si aan kuugu soo diro ogeysiisyada tartamada, kulamada iyo fariimaha.",
            "Si aan app-ka u ilaalino, u hagaajino, una joojino faham-darrada ama xadgudubka."
        ),
        "Cidda la wadaagno xogta" to listOf(
            "Qofka kale ee isticmaala app-ka waxa uu arki karaa magacaaga, username-kaaga, sawirkaaga, ID-gaaga iyo tartamadaada dadweynaha ah.",
            "Adeegyada aan isticmaalno si app-ku u shaqeeyo: Supabase (akoonka, xog-keydka iyo faylasha), Firebase Cloud Messaging (ogeysiisyada), LiveKit (LIVE iyo wicitaanka) iyo, haddii aad dooratid, Google Sign-In.",
            "Ma isticmaalno xayeysiis iyo qalab falanqeyn (analytics) dhinac saddexaad ah, mana iibino xogtaada."
        ),
        "Xakameynta xogtaada" to listOf(
            "Waxaad ka beddeli kartaa magacaaga, username-kaaga iyo sawirkaaga gudaha app-ka (Profile > Edit).",
            "Tirtirka akoonka: Menu > Settings > Akoonkaaga > Tirtir akoonka. Tani waxay tirtirtaa akoonkaaga iyo xogta ku xiran (fariimaha, ciyaaraha, raacitaanka, ogeysiisyada, iwm).",
            "Waa lagaa joojin karaa tirtirka haddii aad weli abaabulaysid tartan furan ama socda: marka hore dhammee ama jooji.",
            "Faylasha la keydiyay (sawirada iyo faylasha chat-ka) waxaa laga nadiifiyaa nidaam nadiifin oo gaar ah, sidaas darteed way ku sii hadhi karaan wakhti yar kadib tirtirka. Diiwaanka maamulka (audit) wuxuu ku hadhaa isagoo aan lagu xirin akoonkaaga."
        ),
        "Ilaalinta" to listOf(
            "Xogta waxaa lagu gudbiyaa isku xirka sugan (HTTPS) waxaana ilaaliya xeerarka gelitaanka ee database-ka."
        ),
        "Isbeddelada iyo xiriirka" to listOf(
            "Haddii aan beddelno siyaasaddan, taariikhda hoose ayaa la cusboonaysiin doonaa.",
            "Su'aalo ama codsi ku saabsan xogtaada: geronymainadmin@gmail.com ama +252616307713 (WhatsApp)."
        ),
    )
}
