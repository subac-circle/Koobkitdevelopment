package com.egerony.app.core.util

import java.io.IOException

class NotConfiguredException : Exception("not configured")

/** The sentence for "the phone cannot reach the server". Screens compare with it to show the "no internet" state. */
const val NO_INTERNET_MESSAGE = "Internet ma jiro. Hubi isku xirka oo isku day mar kale."

/** Used when the cause is unknown; the technical details go to [ErrorLog], not to the screen. */
const val GENERIC_ERROR_MESSAGE = "Cilad ayaa dhacday. Fadlan isku day mar kale."

/** Maps technical exceptions to short Somali messages for the UI. */
fun Throwable.toUserMessage(): String {
    if (this is NotConfiguredException) return "Supabase weli lama habayn. Eeg Phase 3."
    ErrorLog.record(this)
    // anything that means "the phone could not reach the server" (DNS, timeout, connection, TLS), also the ones that are not IOException
    val networkNames = setOf(
        "UnresolvedAddressException", "HttpRequestTimeoutException", "ConnectTimeoutException",
        "SocketTimeoutException", "UnknownHostException", "SSLException", "SSLHandshakeException", "ConnectException",
        // supabase-kt wraps every failed connection into this ("HTTP request to <url> failed")
        "HttpRequestException"
    )
    val isNetwork = generateSequence(this) { it.cause }.any { it is IOException || it.javaClass.simpleName in networkNames }
    val msg = (message ?: "").lowercase()
    val looksLikeConnectionFailure = msg.startsWith("http request to") || "unable to resolve host" in msg ||
        "failed to connect" in msg || "connection abort" in msg || "network is unreachable" in msg
    if (isNetwork || looksLikeConnectionFailure) return NO_INTERNET_MESSAGE
    MESSAGE_RULES.firstOrNull { (keys, _) -> keys.any { it in msg } }?.let { return it.second }
    // Supabase auth rate limit: "...you can only request this after N seconds"
    if ("rate limit" in msg || ("after" in msg && "seconds" in msg)) return "Isku day badan. Fadlan yar sug kadibna isku day."
    if ("password" in msg && ("weak" in msg || "at least" in msg || "characters" in msg)) return "Password-ku aad buu u daciif yahay."
    return GENERIC_ERROR_MESSAGE
}

/** One rule = any of these phrases (lower case, as the backend raises them) -> the sentence for the person. First match wins. */
private val MESSAGE_RULES: List<Pair<List<String>, String>> = listOf(
    // --- 1.20.0: report an issue ---
    listOf("title too short") to "Cinwaanku waa inuu ka badan yahay 3 xaraf.",
    listOf("description too short") to "Sharaxaaddu aad bay u gaaban tahay.",
    listOf("too many files") to "Ugu badnaan 2 sawir ama 1 muuqaal.",
    // --- 1.17.0: live reactions / comments ---
    listOf("too fast") to "Aad u dhaqso badan. Yar sug.",
    listOf("comments closed") to "Faallooyinka waa xidhan yihiin ciyaartan.",
    listOf("match not live") to "Ciyaartu hadda LIVE ma aha.",
    // --- 1.14.0: registration ---
    listOf("already waitlisted") to "Horey ayaad ugu jirtaa liiska sugitaanka.",
    listOf("waitlist full") to "Liiska sugitaanka waa buuxaa (ugu badnaan 50).",
    // --- 1.14.0: reliability + disputes ---
    listOf("no-show not yet") to "Weli waqtigii kuma dhammaan. Sug ilaa countdown-ku eber noqdo.",
    listOf("dispute too late") to "Cabashada waqtigeedii wuu dhacay (48 saacadood ka dib ciyaarta).",
    listOf("dispute exists") to "Cabasho ayaa horey u furan ciyaartan.",
    listOf("evidence limit") to "Waxaad soo gelin kartaa ugu badnaan 5 sawir cabasho kasta.",
    listOf("dispute closed") to "Cabashadan horey ayaa loo xaliyay.",
    listOf("cannot change") to "Natiijadan lama bedeli karo (tartanka ayaa horey u sii socday ama rating-ka waa la xaqiijiyay).",
    listOf("duel disputed") to "Ciyaartan cabasho ayaa ka furan: garsooraha ayaa go'aan qaadanaya.",
    // --- 1.13.1 ---
    listOf("shot limit") to "Waxaad qaadi kartaa ugu badnaan 3 screenshot ciyaar kasta.",
    // --- 1.13.0: Quick Match / Challenge ---
    listOf("game account required") to "Marka hore ku dar magaca ciyaartan (Profile > Game accounts).",
    listOf("duel busy") to "Adiga ama opponent-ku waxaad ku jirtaan ciyaar ama raadin kale. Dhammee marka hore.",
    listOf("duel limit") to "Waxaad haysataa 5 challenge oo sugaya. Jooji mid ka hor intaadan mid cusub dirin.",
    listOf("duel exists") to "Challenge ayaa horey u dhexeeya idinka labadiinna. Sug jawaabta.",
    listOf("duel expired") to "Challenge-kan waqtigiisii wuu dhacay ama qof kale ayaa qaatay.",
    listOf("duel not found") to "Ciyaartan lama helin.",
    // --- 1.11.2 ---
    listOf("request limit") to "Waxaad diri kartaa ilaa 5 fariimood ilaa uu qofku aqbalo codsigaaga.",
    // --- 1.11.0: plans + featured ---
    listOf("plan limit: tournaments") to "Waxaad gaartay tirada tartamada bishan ee Plan-kaaga. Kor u qaad Plan-ka (Menu > Koobkit Plus).",
    listOf("plan limit: players") to "Tirada ciyaartoyda waxay dhaaftay xadka Plan-kaaga. Kor u qaad Plan-ka (Menu > Koobkit Plus).",
    listOf("plan limit: viewers") to "Tirada daawadayaasha waxay dhaaftay xadka Plan-kaaga. Kor u qaad Plan-ka (Menu > Koobkit Plus).",
    listOf("too many pending orders") to "Dalabyo badan ayaad sugaysaa. Sug inta la ansixinayo.",
    listOf("invalid plan") to "Plan-kan lama doran karo.",
    listOf("invalid months", "invalid days") to "Muddada aad dooratay ma saxna.",
    listOf("tournament not open") to "Tartanku ma furna ama ma socdo, markaa lama soo bandhigi karo.",
    listOf("order already decided") to "Dalabkan hore ayaa loo go'aamiyay.",
    listOf("order not found") to "Dalabka lama helin.",
    listOf("invalid price") to "Qiimaha ma saxna.",
    // --- 1.10.0: account deletion + KoobKit ID ---
    listOf("owner cannot delete") to "Akoonka Owner-ka lama tirtiri karo.",
    listOf("active tournaments") to "Marka hore dhammee ama jooji tartamadaada furan ama socda, kadibna tirtir akoonka.",
    listOf("confirmation required") to "Xaqiiji tirtirka.",
    listOf("user not found") to "Qofkan lama helin. Hubi ID-ga ama username-ka.",
    listOf("cannot add yourself") to "Naftaada ma ku dari kartid.",
    listOf("several users match") to "Dad badan ayaa isku magac ah. Isticmaal ID-ga (890...) ama username-ka.",
    listOf("too many moderators") to "Ugu badnaan 5 referee ayaa lagu darsan karaa tartan.",
    listOf("invalid login credentials") to "Email-ka ama password-ka waa khalad.",
    listOf("email not confirmed") to "Email-kaaga weli lama xaqiijin. Fiiri inbox-kaaga.",
    listOf("already registered", "already been registered") to "Email-kan horey ayaa loo diiwaan geliyay.",
    listOf("too many messages") to "Fariimo aad bay u badan yihiin. Xoogaa sug oo isku day mar kale.",
    listOf("too many reports") to "Soo sheegid aad u badan. Isku day berri.",
    listOf("cannot report your own message") to "Fariintaada laftaada ma soo sheegi kartid.",
    listOf("too many pins") to "Waxaad pin gareyn kartaa ugu badnaan 5 fariin chat kasta.",
    listOf("request pending") to "Fariintaadii hore wali looma aqbalin. Sug inuu qofku aqbalo ka hor intaadan mid kale dirin.",
    listOf("request not found") to "Codsigan lama helin.",
    listOf("message not found") to "Fariinta lama helin.",
    listOf("user is banned", "user_banned") to "Akoonkaaga waa la xiray. La xiriir admin-ka.",
    listOf("cannot ban yourself") to "Naftaada ma xiri kartid.",
    listOf("cannot ban an owner") to "Main admin-ka lama xiri karo.",
    listOf("reason too long") to "Sababtu aad bay u dheer tahay (ugu badnaan 200 xaraf).",
    listOf("tournament not active") to "Tartankan ma socdo ama ma furna, lama joojin karo.",
    listOf("team has tournament history") to "Kooxdan waxay hore ugu jirtay tartan, lama tirtiri karo.",
    listOf("team name already used") to "Magacan koox kale ayaa isticmaalaysa.",
    listOf("invalid coach name") to "Magaca tababaraha waa 2-60 xaraf.",
    listOf("invalid phone") to "Lambarka taleefanka waa 5-20 xaraf.",
    listOf("invalid name") to "Magaca kooxda waa 2-60 xaraf.",
    listOf("forbidden") to "Ma haysatid oggolaansho.",
    listOf("username not found") to "Username-kan lama helin. Hubi inuu sax yahay.",
    listOf("user already in team") to "Qofkan horey ayuu kooxda ugu jiray.",
    listOf("team is full") to "Kooxdu waa buuxdaa (ugu badnaan 18 ciyaartoy).",
    listOf("cannot remove the captain") to "Kabtanka lama saari karo. Marka hore dooro kabtan kale.",
    listOf("team needs at least 11") to "Koox waa inay haysataa ugu yaraan 11 ciyaartoy.",
    listOf("too many starters") to "Ugu badnaan 11 ciyaartoy ayaa goobta joogi kara.",
    listOf("invalid position", "invalid lineup", "invalid formation") to "Lineup-ku waa khalad. Isku day mar kale.",
    listOf("username taken") to "Username-kan horey ayaa loo qaatay. Dooro mid kale.",
    listOf("invalid username") to "Username-ku waa inuu ahaadaa 3 ilaa 20 xaraf: a-z, 0-9 iyo _ kaliya.",
    listOf("reserved username") to "Username-kan lama isticmaali karo.",
    listOf("once every 7 days") to "Username-ka waxaad beddeli kartaa 7 maalmood mar.",
    listOf("tournament is full") to "Tartanku waa buuxaa.",
    listOf("too many requests") to "Tartankan codsiyo aad u badan ayaa sugaya. Isku day goor dambe.",
    listOf("private tournament") to "Tartankan waa Private: kaliya link-ga ayaa lagu biiri karaa.",
    listOf("invalid invite") to "Link-ga / code-ka ma jiro ama waa la beddelay.",
    listOf("already answered") to "Codsigan horay ayaa looga jawaabay.",
    listOf("tournament not found") to "Tartankan lama helin (laga yaabo in la tirtiray).",
    listOf("tournament not open") to "Diiwaan gelinta tartankan way xiran tahay.",
    listOf("already joined") to "Horey ayaad ugu biirtay tartankan.",
    listOf("game account required") to "Marka hore samee account-ka ciyaartan.",
    listOf("match cannot be scheduled") to "Ciyaartan lama qorshayn karo hadda (ma diyaar aha).",
    listOf("invalid referee") to "Referee-ku waa khalad.",
    listOf("bracket already exists") to "Bracket-ka horey ayaa loo sameeyay.",
    listOf("at least 2 participants") to "Ugu yaraan 2 ka qaybgale ayaa loo baahan yahay.",
    listOf("cannot change your own role") to "Ma beddeli kartid role-kaaga.",
    listOf("match not live") to "Ciyaartan weli LIVE ma aha.",
    listOf("referee busy") to "Referee-kan kulan kale ayuu ku jiraa wareeggan. Isku mar waxaa loo baahan yahay referee kala duwan; dooro mid kale.",
    listOf("not a referee") to "Qofkan ma aha referee-ka tartankan. Marka hore ku dar Referee-yada tartanka.",
    listOf("match not editable") to "Kulankan hadda referee-giisa lama beddeli karo.",
    listOf("live full") to "Live-kan wuu buuxaa. Tirada daawadayaasha ee abaabuluhu dhigay waa buuxdaa.",
    listOf("invalid viewers") to "Tirada daawadayaasha waa inay ahaataa 2 ama ka badan (ama banaan = xad la'aan).",
    listOf("exactly 2 participants") to "Badhankan waxaa loo isticmaali karaa kaliya marka 2 qof ay ku jiraan tartanka.",
    listOf("host already chosen") to "Qofka kale ayaa horey u diray room code-ka. Sug code-kiisa.",
    listOf("too fast") to "Yar sug (5 ilbiriqsi) ka hor inta aadan mar kale dirin.",
    listOf("invalid room code") to "Room code-ku waa inuu ahaadaa 1 ilaa 60 xaraf.",
    listOf("match not scheduled") to "Ciyaartan weli lama qorshayn.",
    listOf("winner must be a participant") to "Guuleystaha waa inuu ka mid yahay labada ciyaartoy.",
    listOf("invalid score") to "Natiijada gooliska waa khalad.",
    listOf("livekit not configured") to "LiveKit weli lama habayn (secrets).",
    listOf("match not found") to "Ciyaarta lama helin.",
    listOf("invalid size") to "Tirada waa inay noqotaa 1 ilaa 1024.",
    listOf("1 or 2 participants") to "Bilowga degdegga ah wuxuu u baahan yahay 1 ama 2 ciyaartoy.",
    listOf("team required") to "Dooro kooxdaada marka hore.",
    listOf("not your team") to "Kooxdan adiga ma aha.",
    listOf("team limit") to "Waxaad diiwaan gelin kartaa ugu badnaan 5 koox.",
    listOf("team needs 11 to 18") to "Koox waa inay leedahay 11 ilaa 18 ciyaartoy.",
    listOf("exactly one captain") to "Dooro hal kabtan.",
    listOf("sport_teams_owner_name_uq", "duplicate key") to "Magacan ama diiwaankan horey ayuu u jiray.",
    listOf("foreign key", "violates foreign key") to "Lama tirtiri karo, waxay ku jirtaa tartan.",
    listOf("jwt", "not authenticated") to "Fadlan mar kale gal.",
    listOf("permission denied") to "Ma haysatid ogolaansho.",
)
