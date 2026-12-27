package com.egerony.app.data.mock

import com.egerony.app.data.model.AppNotification
import com.egerony.app.data.model.NotificationKind

/** Notifications stay mock until FCM + the notifications table arrive in sub-phase 6/6. */
object MockData {
    val notifications: List<AppNotification> = listOf(
        AppNotification(
            "n1", NotificationKind.READY, "Referee Cabdi", "Ciyaartaada way diyaar tahay",
            "Ciyaartaada eFootball Championship (wareegga 1) waxay bilaabanaysaa 8:00 PM. Fadlan diyaar u noqo 10 daqiiqo ka hor, oo hubi in internet-kaagu fiican yahay.",
            "2h ago"
        ),
        AppNotification(
            "n2", NotificationKind.LIVE, "System", "Ciyaarta waa LIVE hadda",
            "Ciyaartaada waa bilaabatay. Gal Menu > Matches > Gal LIVE si aad u bilowdo wadaagista shaashadda.",
            "3h ago"
        ),
        AppNotification(
            "n3", NotificationKind.RESULT, "Referee Cabdi", "Natiijada waa la daabacay",
            "Natiijada ciyaartaada waa la daabacay. Guuleystaha waa Finished, kan kale waa Failed. Fiiri History si aad u aragto faahfaahinta oo dhan.",
            "4h ago",
            isRead = true
        ),
        AppNotification(
            "n4", NotificationKind.RESCHEDULED, "Admin Khaalid", "Ciyaartaada waqtigeeda waa la beddelay",
            "Ciyaartaada waqtigeedii hore waa la beddelay. Waqtiga cusub waa 8:00 PM. Waan ka xunnahay dhibaatada.",
            "5h ago"
        ),
        AppNotification(
            "n5", NotificationKind.REMINDER, "System", "Xasuusin tartan",
            "eFootball Championship wuxuu bilaabanayaa maalinta berrito. Hubi inaad ku jirto liiska ka qaybgalayaasha.",
            "1d ago",
            isRead = true
        )
    )
}
