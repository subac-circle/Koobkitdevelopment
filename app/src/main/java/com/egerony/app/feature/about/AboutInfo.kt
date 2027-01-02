package com.egerony.app.feature.about

/**
 * The texts of Menu > About and Menu > Contact live HERE, in one place.
 * RULE: whenever a feature is added or changed in the app, update [FEATURES] and [WHATS_NEW] below.
 */
object AboutInfo {
    const val APP_NAME_FIRST = "Koob"
    const val APP_NAME_SECOND = "Kit"
    const val TAGLINE = "Ciyaaraha, Bulshada & Hal-abuurka"
    const val FOOTER = "Ciyaaraha waa Nolol"

    const val ABOUT_TEXT =
        "Koobkit waa app casri ah oo loogu talagalay ciyaartoyda, jecelka ciyaaraha iyo bulshada. " +
            "Waxay kuu keentaa tournaments, natiijooyin, Live Sports, iyo in aad la xiriirto saaxiibadaada."

    const val DEVELOPER = "SomNova Developer Team"
    const val DEVELOPER_SLOGAN = "Together for a better app experience."

    /** (emoji, text) - shown in 2 columns. Keep it short. */
    val FEATURES = listOf(
        "\uD83C\uDFC6" to "Tournaments & Bracket",
        "\uD83D\uDD14" to "Ogeysiisyo (Alerts)",
        "\uD83D\uDCFA" to "Live: shaashad & kaamarad",
        "\uD83C\uDFC1" to "Natiijo otomaatik ah + forfeit",
        "\uD83D\uDD52" to "History ciyaaraha dhammaaday",
        "\uD83D\uDCF8" to "Status 24 saac",
        "\uD83D\uDD0A" to "Codka ciyaarta LIVE (mute)",
        "\uD83D\uDCAC" to "Chat gaar ah (username)",
        "\uD83D\uDC65" to "Bulshada & Chat kooxda",
        "\uD83D\uDCE1" to "Live Sports",
        "\u26BD" to "Natiijo & goal Live ah",
        "\uD83D\uDEE1\uFE0F" to "Amni Sare",
        "\u26A1" to "& More..."
    )

    /** Latest changes, newest first. Add a line when something new is released. */
    val WHATS_NEW = listOf(
        "1.30.0: Naqshad cusub: midabada navy/dahab/cagaar/buluug + icon cusub (koob + taaj)",
        "1.29.1: \"No Tournaments Yet\" wuxuu soo baxaa marka tartan furan/socda la'aan yahay",
        "1.29.0: Home cusub: hero banner, 5 kaar ciyaaraha, Quick Match; \"No Tournaments Yet\" kaliya marka tartan la'aan yahay",
        "1.28.0: Ciyaartoy kasta wuxuu u diri karaa sawirka natiijada; referee/abaabulaha ayaa qora natiijada (LIVE-ka daawasho looma baahna)",
        "1.27.2: Matches > Dhamaaday: natiijooyinka waa liis sida Live Sports (magaca tartanka + ciyaartoyda)",
        "1.27.1: Kaarka natiijada wuxuu muujiyaa magaca tartanka + taariikhda",
        "1.27.0: Release build (R8) = APK yar + deg-deg; hubinta ammaanka DB",
        "1.26.0: Wizard-ka tartanka wuxuu muujiyaa \"Bilaash\" (wajiga 1aad)",
        "1.25.7: GitHub APK wuxuu isticmaalaa furaha debug-ka Termux",
        "1.25.6: Google sign-in muujiyaa sababta marka la joojiyo",
        "1.25.5: Jiid-hoos wuxuu cusboonaysiiyaa posters-ka + bogga tartanka (15s)",
        "1.25.4: Auto-refresh 3 ilbiriqsi -> 5 daqiiqo (liisaska)",
        "1.25.3: Saxid GitHub build (setup-android)",
        "1.25.2: GitHub Actions build (APK-ga cusub ayaa laga dhisaa GitHub)",
        "1.25.1: Saxid qalad build (TextWrap)",
        "1.25.0: Luqad buuxda (Soomaali/English/Carabi) + tartan furan wuxuu leeyahay sawirka koobka weyn",
        "1.24.3: Saxid qalad build (Lang.kt setLang/setCountry)",
        "1.24.2: Saxid qalad build (KoobkitApp)",
        "1.24.1: Saxid qalad build (container)",
        "1.24.0: Luqadaha (Somali, English, العربية) + wadanka (193 wadan, calan + magac gaaban sida SOM, UAE): waxaa la doortaa marka la is diiwaangelinayo, waxaana laga beddeli karaa Settings iyo Beddel profile (oo leh Light/Dark); calanka iyo wadanka ciyaartoyga waxay ka muuqdaan liiska ku biiray tartanka; Carabi = RTL",
        "1.23.0: Menu > Admin panel (admin kaliya): tirada active/unactive users (live, taabo si aad u aragto liiska), Referee panel, Create tournament, Maaree tartamada, Users & Role, Koox Sports iyo Dalabyada lacagta (waa laga saaray Beddel profile); Beddel profile: magaca/lambarka Kaydi wuxuu noqdaa calaamad edit; Shake-to-Report waxay u baahan tahay 2 shake oo is xigta",
        "1.22.0: Natiijada tartanka (Menu > Matches > Dhamaaday > tartanka): badhan \"La wadaag natiijada (sawir)\" oo sameeya kaar sawir ah (profile-yada labada ciyaartoy, natiijada, guulaystaha, abaalmarinta, daawadayaasha, daqiiqadaha, goals) oo midabka ciyaarta leh (FC Mobile cagaar, eFootball buluug/casaan) si loogu wadaago WhatsApp/TikTok",
        "1.21.2: Sawirka profile-ka (avatar): border-ka dahabka/cagaarka waa laga saaray meel walba; sawirada waxaa lagu kaydiyaa taleefanka (disk + memory) si aanay u baahnaan internet mar kasta",
        "1.21.1: Cabashada (Disputes): hadda waxaa ku jira screenshots-ka referee-ga ee labada ciyaartoy, magaca iyo natiijada referee-gu qoray",
        "1.21.0: Referee-ga: badhan \"📸 Qaad\" (sawir caddayn ah wakhti kasta) + sawir toos ah ~3s kadib goal (ugu badnaan 6); sawirada waxay ku muuqdaan natiijada tartanka oo leh calaamad: natiijada ugu dambaysay ama inta ciyaarta socotay",
        "1.20.1: Saxid qalad build (Shake-to-Report)",
        "1.20.0: Report an Issue: cinwaan, sharaxaad (1000 xaraf), 2 sawir AMA 1 muuqaal (ugu badnaan 2 daqiiqo), Submit; Shake-to-Report (taleefanka rid si boggu u furmo, waa la damin karaa); owner/staff waxay arki karaan warbixinnada; Menu > Report an Issue",
        "1.19.3: Badhan cusub \"Dir qaladka\" (Ku saabsan > Faahfaahinta farsamada): wuxuu WhatsApp/Telegram ku dirayaa nooca app-ka, taleefanka, crash-kii ugu dambeeyay iyo qaladaadka; APK waxaa sidoo kale lagu kaydiyaa magac nooca leh",
        "1.19.2: Saxid qaladaadkii build-ka (LiveKit WebRTC imports)",
        "1.19.1: Menu > Matches > Dhamaaday > tartanka: qaybta natiijada referee-ga (daawasho, daqiiqado) iyo qaybta screenshots-ka labada ciyaartoy (magaca kor ku qoran); qof walba wuu arki karaa",
        "1.19.0: Tartan kasta waxaa bilaabi kara kaliya abaabulihiisa (owner/admin ma bilaabi karaan; waxay joojin karaan LIVE ama tartanka). Marka referee-gu ciyaarta dhammeeyo, app-ku wuxuu qaadaa sawir ka mid ah shaashadda labada ciyaartoy (caddayn) oo la keydiyo la socota dhibcaha referee-gu qoray; waxaa laga arkaa bracket > ciyaarta. Screen share-ka ciyaartoyga si otomaatik ah ayuu u joogsadaa marka ciyaartu dhammaato ama la joojiyo",
        "1.18.3: Referee-ka LIVE: madowga waa laga saaray, kaliya 2 button (+ / −) oo is-qarsada 5s kadib, shaashadda markii la taabto way soo noqdaan; PUBG/Free Fire waa Kill",
        "1.18.2: LIVE: muuqaal cad (720p, 30 fps, hal lakab) iyo cod nadiif ah (shaandhooyinka codka waa la xiray, DTX waa la joojiyay)",
        "1.18.1: Posters FC Mobile (LIVE, Dhamaaday \"A WON\", Soo biirid, Buuxa); app-ku wuxuu is-cusboonaysiiyaa 3 ilbiriqsi kasta; Home waxaa laga saaray kaararka ciyaaraha, Live Sports waxaa loo guuray Menu",
        "1.18.0: Posters cusub oo eFootball iyo FC Mobile: Soo biirid (x/y Joined + JOIN NOW), buuxa (\"Notify me when start\" — waxaad heli doontaa ogeysiis marka uu bilaabmo), LIVE iyo Dhamaaday (natiijada, goals-ka, guulaystaha). Taabo poster-ka dhamaaday si aad u aragto faahfaahinta: goals, daqiiqadaha, waqtiga bilowga/dhamaadka, abaalmarinta, sponsor-ka iyo dhammaan ciyaaraha",
        "1.17.1: Thumbnail cusub oo eFootball LIVE ah (labada ciyaartoy ee dhabta ah, profile-kooda iyo magacyadooda, VS iyo LIVE NOW) — waxaa laga arkaa Home, Tartamada Caansan, Live tab iyo Menu > Matches > Live",
        "1.17.0: Bracket-ka waa la taabankaraa — ciyaar kasta taabo si aad u aragto ciyaartoyda, natiijada, xaaladda (LIVE), garsoorka, waqtiga, nooca; \"Gal LIVE\" marka ay socoto, \"Result Card\" marka ay dhammaato. Live-ka: reactions yar oo ikhtiyaari ah (❤️🔥😮👏) iyo faallooyin gaagaaban (200 xaraf) oo la ilaaliyo (garsoore/abaabule/qoraagu way tirtiri karaan)",
        "1.16.0: Achievements (First Win, 10 Wins, 1v1 Master, First Champion, Tournament King, Perfect Run, Live Star iyo streak-yada 3/5/10) oo ku jira profile-ka; Head-to-Head markaad profile ciyaartoy ku aragto oo aad hore isula ciyaartay (isku-dar, guulo, ugu dambeyntii, ugu fiicnaan); Result Card: marka ciyaar dhammaato (taariikhda Quick Match) waxaad arkaysaa guuleystaha, natiijada, rating-ka, MVP, kadibna \"Share Result\" oo sawir KoobKit leh la wadaago",
        "1.15.0: Samee tartan waa Wizard hadda: tallaabo-tallaabo (Fudud 4 tallaabo, Dhamaystiran 6), qabyadu waa lagu kaydiyaa taleefanka. Diiwaan gelin: dooro in codsiyada aad aqbalayso mise qof walba toos ku biiro; marka tartanku buuxsamo ciyaartoyda dambe waxay galaan liiska sugitaanka (ilaa 50; goob marka ay banaanaato qofka ugu horreeya ayaa la geliyaa), booskaaga (#) ayaad aragtaa, abaabuluhuna wuu arkaa liiska",
        "1.14.0: Kalsooni: countdown iyo \"Waan diyaar ahay\" (check-in) ciyaar kasta; haddii opponent-ku ma iman, \"Opponent-ku ma iman\" = guul forfeit (Quick Match) ama cabasho garsoore (tartan). Cabasho: sabab + faahfaahin + ilaa 3 sawir caddayn (Match Room, taariikhda Quick Match, Matches). Garsoore (abaabule/referee/moderator/owner) ayaa go'aan qaata: dejii guule (rating-ka ayaa la saxaa), dib u ciyaar, digniin ama diid. Quick Match: haddii natiijooyinku 3 jeer isma waafaqin cabasho ayaa si toos ah u furmaysa. Menu > Cabashooyin",
        "1.13.1: Quick Match: badhan yar oo khafiif ah ayaa ka muuqda shaashadda ciyaarta (Match Room > Daar badhanka screenshot-ka); taabo si aad u qaadato screenshot ku kaydsan KoobKit (gallery-ga ma gelayo), labada ciyaartoy way qaadi karaan, ogeysiis ayaa loo diraa opponent-ka. Taariikhda Quick Match waxay muujisaa screenshot-ka weyn + natiijada haddii labaduba isku raaceen. Live tab: qayb cusub \"Quick Match LIVE\" (kuwa screen share furay) iyo tartamada caadiga ah",
        "1.13.0: Quick Match (Home + Menu): dooro ciyaarta (eFootball / FC Mobile) iyo nooca, app-ku wuxuu raadiyaa opponent Rating-kaaga ku dhow; Aqbal / Diid, Match Room (LIVE + room code), labadiinuba gudbiya natiijada (haddii isma waafaqaan 3 jeer ciyaarta waa la joojiyaa) iyo Rating ELO. Challenge: badhanka Challenge ee Profile-ka qof kale; Open Challenge: qof kasta oo ku habboon ayaa ku biiri kara. Ciyaarahan waxay saameeyaan Rating-ka (isla ciyaartoyga ugu badnaan 3 jeer 24 saac)",
        "1.12.1: Samee tartan cusub: foom u gaar ah ciyaar walba (eFootball, FC Mobile, PUBG, Free Fire, Sports). 5 meelood oo muhiim ah ayaa hortaada ah (magac, tirada, nooca, iyo 2 doorasho oo ciyaarta u gaar ah); inta kale waxay ku jirtaa badhanka weyn \"Advance settings\". Haddaadan gelin, app-ku wuxuu isticmaalaa default-ka",
        "1.12.0: Gaming identity: Rank (Bronze ... Champion), Rating ELO, Level + XP, Win Streak, Season (bishii) iyo Rank History ee Profile-ka; Leaderboard (Menu). Waxaa la tiriyaa ciyaaraha tartamada leh 4+ ciyaartoy kaliya; tirada la tiriyey waxay ku xiran tahay xogta dhabta ah",
        "1.11.2: Menu > Matches cusub oo leh 3 tab: Dhamaaday (daawaday, ku biiray, watch time abaabulaha, referees, guulaystaha), Live (taabo oo gal) iyo Aan bilaaban (x/y, jadwal, ciyaartoyda). History waa laga saaray Menu. Watch time dhab ah (la xisaabiyo daawadayaasha). Codsiyada fariimaha: icon Chat-ka ku jira, akhri fariimaha, Block / Add (magac), ugu badnaan 5 fariimood ka hor aqbalidda. Goal banner: 3s, dhinacyada ayaa isu soo uruura, kadib kor ayuu u baxaa. Ogeysiis: kuwa aad follow-garaysid natiijadooda iyo tartamadooda cusub; organizer-ka marka tartanku dhammaado",
        "1.11.0: Koobkit Plus (Menu): Plan-kaaga iyo isticmaalkaaga, dalbo Plus/Pro/Max (EVC Plus, Zaad, Sahal), dalabyadaadii. Soo bandhig tartanka: organizer-ku wuxuu ka dhigi karaa Home-ka ugu sarreeya. Owner: Dalabyada lacagta (ansixi/diid)",
        "1.10.0: Tirtir akoonka (Settings > Akoonkaaga), Privacy Policy, 3 shaashadood oo hordhac ah, fariimo khalad oo cad, iyo qalabka release signing",
        "1.9.0: Profile, Menu, History iyo Link (casuumaad) oo cusub (madow + dahab)",
        "1.8.2: KoobKit ID (890xxxxxxx) qof walba: ku raadi chat-ka, referee-ga iyo Home search; crash-ka internet-ka go'ay (Realtime) waa la xalliyay; magaca sign-up waa saddex",
        "1.8.0: Live iyo Chat cusub (madow + dahab), icon cusub oo koob ah, magaca KoobKit ee About, sawirrada ciyaaraha cusub. Midabka madow + dahab ayaa lagu bilaabayaa hal mar (Settings kaga beddel haddii aad rabto)",
        "1.7.1: Waa la saxay khalad dhismaha (Tournaments banner). Wax kale oo cusub ma jiraan",
        "1.7.0: Home iyo Tournaments cusub (madow + dahab). Home: LIVE NOW, record-kaaga dhabta ah, tartanka caansan iyo Top Tournaments. Tournaments: filters ciyaaro + xaalad (LIVE, Open, Ongoing, Finished), banner la rogrogi karo, kaararka tartamada iyo badhanka Create",
        "1.6.0: Muuqaal cusub madow + dahab. Midabada, bar-ka hoose (Home, Tournaments, Live, Chat, Profile), badhamada, chips-ka iyo loading cusub. Shaashadaha kale waxay ku iman doonaan nooca xiga",
        "1.5.2: Xasillooni. Haddii app-ku xirmo, markaad dib u furto waxaad koobi garayn kartaa warbixinta khaladka",
        "1.5.1: Waxa la saxay khalad dhismaha (Live tab). Wax kale oo cusub ma jiraan; dhammaan 1.1.0 - 1.5.0 halkan ayay ku jiraan",
        "1.5.0: Kaarka tartanka dhamaaday. Menu > History > Dhamaaday iyo Menu > Tartamadayda > Dhamaaday: calaamadda Dhamaaday (ama LIVE guduudan haddii uu socdo), profile-ka A vs profile-ka B iyo natiijada, guuleystaha iyo abaalmarinta, mudada ciyaarta, inta daawatay, watch time, follows iyo ciddii ku soo biirtay",
        "1.4.0: Daawadayaasha LIVE. Inta daawanaysa hadda waa la arkaa (calaamadda LIVE + tirada) Live tab-ka, Tartamadayda iyo Profile. Xadka daawadayaasha: dooro Xad la'aan, 10, 20, 50, 100 ama tiro kale; qofka baxay meeshiisa waa banaanaanaysaa",
        "1.3.0: Referee kulan walba. Tartanka \"Isku mar\" wuxuu u baahan yahay referee gooni ah kulan walba: abaabuluhu wuu doortaa referee kulan kasta (ama App-ku si toos ah ayuu u doortaa), referee-ga waxaa soo gaaraya ogeysiis. Haddii referee-yo kuma filna, kulamadu ma bilaabmaan ilaa la daro. Live tab: tartan leh dhowr kulan LIVE ah wuxuu muuqdaa hal kaar (thumbnail-ka ciyaarta), marka la taabto wuxuu furaa liiska A vs B, C vs D",
        "1.2.0: Habka kulamada LIVE. Foomka tartanka: dooro Hal hal (kulan keliya ayaa LIVE ah, 1 referee ayaa ku filan) ama Isku mar (A vs B iyo C vs D isla markiiba, referee kulan walba). App-ku wuxuu xisaabiyaa tirada referee-yada loo baahan yahay. Marka hal hal la doorto, badhanka Bilow kulanka xiga ayaa kulan kasta bilaabaya",
        "1.1.0: Tartamada oo la habeeyay. Menu > Tartamadayda: kuwa aad samaysay ama ku ciyaarto kaliya, saddex qaybood: Aan bilaaban, Socdo, Dhamaaday (kuwa LIVE waxay leeyihiin calaamad LIVE oo guduudan). Profile: qaybaha Aan bilaaban iyo Socdo. Menu > History: dhammaan tartamada (Aan bilaaban iyo Dhamaaday). Tournaments tab: kuwa aan bilaaban oo keliya. Swipe: Home > Tournaments > Live > Chat > Profile (iyo dib u noqosho)",
        "1.0.3: Waxa la saxay khalad dhismaha (bogga Waxa cusub). Dhammaan isbeddellada 1.0.0 - 1.0.2 waxay ku jiraan halkan: Koobkit magac, bell Alerts, Chat tab, Live Sports alerts, koobkit.apk",
        "1.0.2: Email-ka xiriirka (Menu > Contact iyo About) waa koobkit5@gmail.com",
        "1.0.1: Magaca app-ka hadda waa Koobkit meel kasta, APK-guna waa koobkit.apk. Cusboonaysiinta app-ka waxay ka timaaddaa bogga cusub ee soo dejinta (koobkit.github.io/koobkit-download)",
        "1.0.0: Koobkit 1.0! Home: raadinta iyo Menu waa hal bar yar, dhinaciisana waxaa yaal qolfoyga (bell) Alerts oo leh dhibic cas marka fariin cusub jirto. Hoose: Alerts waxaa lagu beddelay Chat (Chat Menu-ga waa laga saaray; Chats, Status, Calls iyo Settings waxay kor ka yihiin). Live Sports: digniinaha goolka, bilowga iyo dhammaadka hadda waxay ku jiraan Menu > Live Sports > qolfoyga midig sare. About > Waxa cusub hadda waa bog gooni ah oo fallaar leh",
        "0.73.0: Foomka tartanka wuxuu leeyahay xad daawadayaal LIVE: Xad la'aan (default) ama tiro (ugu yaraan 2, ciyaartoyda iyo refreeska laguma tiriyo). Marka uu buuxsamo, qof cusub wuxuu arkayaa \"Live-kan wuu buuxaa\"",
        "0.72.0: Amniga LiveKit: LiveKit-ga (URL) hal akoon ayaa isticmaali kara; haddii akoon kale isku dayo waa la diiday oo mulkiilaha ayaa digniin helaya. Digniinaha waxaad ka arkaysaa Menu > LiveKit-kaaga > icon-ka yar ee midig sare (Amniga Koobkit). Digniino isticmaal ah: 70%, 80%, 90%, 95% iyo 100%",
        "0.71.0: Magaca app-ku hadda waa Koobkit, iyo icon cusub. Naqshad cusub: Light mode (default) iyo Dark mode; ka dooro Menu > Settings > Muuqaalka. Home, bottom bar iyo kaararka ciyaaraha waa la casriyeeyay",
        "0.70.0: Chat: marka fariin la riixo waxaa soo baxaya bar ka sarreeya (jawaab, xiddig, tirtir, forward, copy, pin ugu badnaan 5); Contact cusub (magac + username); raadinta Chats waxay helaysaa dadka username-kooda; fariimaha oo dhan waa la soo wargelinayaa",
        "0.69.0: Codsiyada fariimaha: haddii qof aan saaxiibkaa ahayn kuu soo diro fariin, waxay u dhaceysaa \"Codsiyada fariimaha\" (Aqbal / Iska dhaaf / Block); ilaa la aqbalo wuxuu diri karaa hal fariin oo keliya",
        "0.68.0: Gudub tab-ka: u gadi bidix si aad u aado Home → Tournaments → Live → Profile; u gadi midig si aad dib ugu noqoto, Home-ka midig u gadiyana wuxuu furayaa Menu-ga",
        "0.67.0: Home: calaamadda raadinta 🔍 (ag taal Menu-ga) waxay furaysaa bog raadin sida TikTok: fallaadh dib, goobta qoraalka (\"Raadi tournament ama abaabule...\") iyo badhanka Search; natiijooyinka hoos ayay ka soo muuqdaan marka aad wax qorto",
        "0.66.0: Jiid hoos (pull to refresh) Home, Tournaments, Live, Notifications, Chat iyo Profile: liiska si degdeg ah ayuu u cusboonaysiiyaa. Marka aad liiska gaarto dhammaadkiisa, shaashadda waxay yar u soo booddaa (bounce) oo dib ayay u laabataa",
        "0.65.0: Si aad tartan u samayso waa inaad marka hore gelisaa LiveKit-kaaga (Menu > LiveKit-kaaga): tartankaaga oo dhan (ciyaartoyda, referee-ga, daawadayaasha) wuxuu isticmaalaa LiveKit-kaaga. Fariimaha goal-ka waxay hadda ka soo muuqan karaan ciyaarta dusheeda (Display over other apps, waa la weydiiyaa hal mar marka aad bilowdo wadaagista)",
        "0.64.0: Profile-kaaga hadda waa sida TikTok: sawir, magac, @username, Following, Followers iyo Tartamo (tirada tartamada aad samaysay), iyo liiska tartamadaada. Taabo Following ama Followers si aad u aragto dadka (Following / Followers / Friends, raadin); qofka ku soo raaca waxaad arkaysaa Follow back, markaad labadiinuba is raacdaan waxaad noqotaan Friends. \"Beddel profile\" wuxuu furaa magaca, taleefanka iyo game accounts. Ka bax (Sign out) hadda waa Menu-ga, badhanka ugu dambeeya",
        "0.63.0: Menu > LiveKit-kaaga: marka aad kaydiso waxaad aragtaa dashboard: magaca project-ka (ama URL-kiisa), daqiiqadaha iyo data-ga la isticmaalay (qiyaas), iyo imisa ciyaartoy / referee / daawade ayaa LIVE ku jira hadda. Foomka wuxuu leeyahay magac ikhtiyaari ah iyo badhanka furLivekit.com. Admin-ka: badhanka Projects wuxuu u beddelaa project kale",
        "0.62.0: Referee-ga: Live tab wuxuu tusaa \"You are the referee\" ciyaarta uu maamulo; shaashadda hoose waxaa ka muuqda A (kor) iyo B (hoose) oo leh + Goal iyo Tir (haddii khalad dhaco). Ciyaartoyga: marka goal la qoro wuxuu arkaa fariin kor ka soo dhacda (\"Waxaad leedahay 1 goal\" / \"Waxaa lagu leeyahay 1 goal\"), ma aha notification bar. Abaabulaha: qaybta Referee-yada (ku dar username) iyo xirista diiwaan gelinta. Haddii tartanku ku socdo LiveKit-kaaga, referee-yada Koobkit kuma jiraan. Sawirka ciyaarta ma soo celinayo marka shaashadda la wareejiyo",
        "0.61.0: Profile abaabule (sida TikTok): sawir, magac, @username, Following, Followers iyo Tartamo (tirada tartamada uu sameeyay), badhamada Follow / Follow back iyo Message, iyo liiska tartamadiisa. Fur tartan oo taabo \"Abuuraha tartanka\" si aad profile-ka u aragto",
        "0.60.0: Home cusub: banner, Top Tournaments (4-ta ugu ciyaartoy badan), raadin (magac tartan ama abaabule) oo ku jirta Home, Tournaments iyo Live. Kaadhka tartanku wuxuu hadda leeyahay thumbnail-ka game-ka (eFootball, FC Mobile, PUBG, Free Fire)",
        "0.59.1: Owner-ka: Menu > LiveKit-kaaga wuxuu hadda ka dhigan yahay pool-ka Koobkit (ku dar ilaa 20 LiveKit project). Ciyaar kasta waxay u dhegtaa project-ka ugu yar isticmaalka; marka mid buuxsamo, ciyaaraha cusub waxay u wareegaan kan kale, ciyaar LIVE ah ma joogsato. Waxaa la arkaa isticmaalka qiyaasta ah",
        "0.59.0: Menu > LiveKit-kaaga: abaabuluhu wuxuu geli karaa LiveKit project-kiisa (URL, Key, Secret). Waa la hubiyaa, waa la kaydiyaa si qarsoon, dib looma arkaa; tartamadiisa LIVE-ka wuxuu isticmaalaa project-kaas",
        "0.58.0: Noocyo cusub oo tartan: Round Robin (sida Premier League: qof walba qof walba ayuu la ciyaaraa, wareeg-wareeg, guul 3 / barbar 1 / guuldarro 0, table-ka dhibcaha) iyo Round Robin + Knockout (koox-koox, 2-ka ugu sareeya ayaa gala Knockout). Ikhtiyaar: laba wareeg (guri iyo safar). Barbar waa la ogol yahay ciyaaraha liigga. Abaabuluhu wuxuu riixaa \"Bilow ciyaaraha diyaar ah\" markii wareeg dhammaado. Ugu yaraan 2, ugu badnaan 100 ciyaartoy (kooxaha: ugu yaraan 8)",
        "Link-ga tartanka Private: haddii lagu soo diro chat-ka Koobkit, taabo \"Fur oo ku biir tartanka\" oo toos ayuu kuu furayaa kuuna biirinayaa (isla sidaas link-ka dibadda egerony://t/CODE)",
        "Tartan Public ama Private: markaad tartan samaynayso dooro Public (qof walba wuu arkaa, ku biirista waxay u baahan tahay oggolaansho) ama Private (link/code keliya). Public: qofka ku biiraya wuxuu arkaa \"Codsigaaga waa la gudbiyay\", abaabuluhuna wuxuu helaa ogeysiis leh Aqbal / Diid, ciyaartoygana wuu ogaysiisan yahay. Private: Menu > Link (casuumaad), ku qor code-ka oo toos ugu biir",
        "Maareynta tartanka: riix dheer tartanka: ka dhig Private/Public, Delete for me, ama Delete anyone (cidna ma arki karto; haddii uu socdo marka hore waa la joojiyaa). Menu > Tartamadayda wuxuu tusaa tartamadaada. Ugu badnaan 100 ciyaartoy",
        "0.56.0: Qofka tartanka sameeyay (haddii uu referee noqday) wuu bilaabi karaa tartanka: dhammaan ciyaaraha wareegga 1aad (4 qof = 2 ciyaar) isla markiiba waa LIVE, kuwa guuleystana waxay ugu gudbayaan finalka. Waxaa kale oo la saxay wareegga shaashadda (portrait/landscape) ee LIVE.",
        "Qof kasta wuu abuuri karaa tartan: Menu > Samee tartan, ama Tournaments > Tartamadayda. Waxaad dooranaysaa ciyaarta, magaca, tirada iyo inaad adigu referee noqoto mise aad iska dhaafto. Tournaments wuxuu hadda leeyahay Tartamada (dhammaan) iyo Tartamadayda (kuwa aad abaabushay), kuwaas oo aad wax ka beddeli kartid ama joojin kartid",
        "Icon cusub: launcher-ka iyo logo-ga app-ka waa koob, gaashaan, dahab iyo caleemo. Midabka app-ka oo dhan waa la beddelay: teal madow, orange, bunni iyo dahab (badhamada, bottom bar, kaararka iyo Home)",
        "Offline O2: marka internet jiro app-ku si aamusan ayuu u kaydiyaa xogta muhiimka ah (profile, dhammaan tartamada oo ay ku jiraan kuwa dhammaaday iyo kuwa la joojiyay, faahfaahinta kuwa ugu dambeeyay, ciyaaraha, taariikhda, account-yada iyo kooxaha), si aad u aragto marka internet la'aado. Marka internet la'yahay, Tartamada iyo Matches waxay tusaan \"Cusboonaysiintii u dambeysay\"",
        "Offline O1: qoraalada farsamada (HttpRequestException iwm.) lagama arko shaashadaha. Marka internet la'aan la joogo waxaa soo baxaya \"Internet ma jiro\" oo leh sharaxaad cad iyo badhan \"Isku day mar kale\"; khaladaadka kale waxay leeyihiin fariin gaaban oo la fahmi karo. Faahfaahinta farsamada waxaa laga helaa Menu > About > Faahfaahinta farsamada (taageero)",
        "Naqshad cusub (R1+R2): midabka Koobkit (buluug, guduud, navy, purple, madow iyo cad) oo ku jira app-ka oo dhan, icon-ka G (launcher iyo gudaha app-ka), Home oo leh kaarar gradient ah, iyo bottom nav oo leh pill midab leh. Bogga website-ka wuu la mid yahay",
        "LIVE codka (L1): marka referee ama admin hadlayo, daawadayaasha iyo ciyaartoyda waxay arkaan \"Referee/Admin wuu hadlayaa\" ilaa uu mute galo. Haddii shaashad la daawanayo oo codka ciyaarta aanu imaanayn 8 ilbiriqsi, waxaa soo baxaya digniin",
        "Tartamada oo cusub: kaarka tartanka wuxuu leeyahay sawirka ciyaarta, \"Ku soo biiray 1/6\", nooca (Knockout), match format (Best of 3), region iyo platform. Faahfaahinta waxaa ku jira game rules iyo sponsor. Admin-ku wuxuu ku qori karaa fields-kan marka uu sameynayo ama wax ka beddelayo tartanka (bilaash, lacagta dhawaan)",
        "Status S3: ka jawaab status-ka qof kale: dooro ❤️ 😂 👍 🔥 😮 ama qor jawaab, waxay u tagtaa chat-ka gaarka ah ee qofka, iyadoo la tusayo status-ka aad ka jawaabayso. Marka aad wax qorayso status-ku wuu istaagayaa",
        "Ogeysiis cusboonaysiin: marka version cusub la daabaco, app-ku wuxuu ku tusayaa \"Version cusub ayaa diyaar ah\" oo ku gudbinaya soo dejinta. Menu > About > \"Hubi cusboonaysiin\" ayaa gacanta ku hubisa",
        "Status S2: taabo 👁 si aad u aragto yaa daawaday status-kaaga, \"Aamusi\" si aad u qariso status-ka qof, taabo oo hay si aad u joojiso status-ka, iyo sawirada dhacay si otomaatik ah ayaa looga tirtiraa kaydka",
        "Status (Chat > Status): dhig status qoraal ah (oo midab leh) ama sawir + qoraal. Dadka aad chat gaar ah la leedahay ayaa arka, wuxuuna libdhayaa 24 saac kadib. Daawo status-ka (taabo si aad u sii gudubto), arag inta qof ee daawatay, oo tirtir",
        "History & Dhammaaday: ciyaar kasta oo dhammaatay waxay leedahay poster \"COMPLETED\" oo muujinaya natiijada, guuleystaha, muddada ay socotay, goorta la bilaabay iyo goorta ay dhamaatay (Menu > History iyo Tournaments > Dhammaaday)",
        "Kooxaha: wicitaan codka kooxda (qof walba wuu ku biiri karaa), qofka hadlaya sawirkiisa waxaa ku wareegaya giraan cagaar ah",
        "Kooxaha: dooro xubno ka mid ah contacts-kaaga ama username, admins (creator ayaa admin sameeya), kooxda admins-ka kaliya fariin diri kara, fariin \"kugu daray group-ka\"",
        "Wicitaan: Reject/Accept ka notification-ka way shaqeeyaan xitaa app-ka oo xiran; badhan Cancel oo joojiya codka reject / no-answer; Ringing/Calling oo sax ah marka app-ka callee xiran yahay",
        "Chat: New group (kooxo leh magac, xubno, ku dar / ka saar / ka bax, push), macluumaadka kooxda",
        "Gal: Continue with Google (akoonka Google ee telefoonka)",
        "Menu > Chat: bottom navigation cusub (Chats, Status, Calls, Settings), liiska wicitaannada, search + filters, Mark all as read",
        "Ciyaar jireed (kaamarad): qofka duubaya wuxuu arkaa kaamaradiisa (preview), tirada daawadayaasha, flip camera; kaamaradu ma noqoto live haddii aan la furin",
        "Chat: voice & video call (Ringing/Calling, Accept/Reject, codadka ring / diid / jawaab-la'aan, log-ka chat-ka)",
        "Chat: scrolling si fudud oo degdeg ah (fariimaha waa la diyaariyaa hal mar, sawirada waa la xasuustaa)",
        "Chat: muuqaal cusub (madow + cagaar neon), wallpaper, bubbles cusub, badhamada video/voice (wicitaanku dhawaan)",
        "Natiijada: kan goolal badan wuu guuleystaa si otomaatik ah (referee: 1 taabasho)",
        "Referee: \"Ka saar ciyaartoyga\" (forfeit), kan kale wuu guuleystaa",
        "Live: codka ciyaarta waa la maqlayaa (badhanka Codka = mute)",
        "Live: ciyaartoygu wuu maqlayaa referee-ga marka uu mic furo",
        "Chat: waxaa si degdeg ah u furma (cache), offline ayaad akhrin kartaa",
        "Chat: tirtir fariinta \"for me\" ama \"for everyone\"",
        "Chat: sawirka profile-ka ayaa ka muuqda fariin kasta iyo xaga sare",
        "Chat gaar ah: raadi username, la hadal qof keliya (sida WhatsApp)",
        "Live tab: poster \"A VS B\" ciyaar kasta, sawirka ciyaartoyga",
        "Chat kooxda: push fariinta, kamarad, Menu > Chat",
        "Tijaabo 1 ciyaartoy: tartan 1 ilaa 1024",
        "Goal Live ah oo score-ka lagu arko",
        "Menu > About iyo Contact"
    )

    // ---- Contact ----
    const val PHONE_DISPLAY = "+252 61 630 7713"
    const val PHONE_DIAL = "+252616307713"
    const val WHATSAPP_URL = "https://wa.me/252616307713"
    const val EMAIL = "koobkit5@gmail.com"
}
