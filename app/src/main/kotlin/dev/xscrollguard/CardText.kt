package dev.xscrollguard

/** The block card's two lines. One fixed wording per reason: nothing rotates. */
data class CardText(val title: String, val detail: String? = null) {
    companion object {
        fun reelsSpent(allowanceMinutes: Int) = CardText(
            "Reels are done for today",
            "$allowanceMinutes of $allowanceMinutes min used. Back at midnight.",
        )

        fun socialSpent(allowanceMinutes: Int, messagesStayOpen: Boolean = false) = CardText(
            "Social apps are done for today",
            "$allowanceMinutes of $allowanceMinutes min used. " +
                if (messagesStayOpen) "Messages stay open." else "Back at midnight.",
        )

        fun socialLow(leftMinutes: Int, allowanceMinutes: Int) = CardText(
            "$leftMinutes min of social apps left today",
            "${allowanceMinutes - leftMinutes} of $allowanceMinutes min used.",
        )

        fun nsfwBlocked(appLabel: String, fromPicture: Boolean, closedMinutes: Int) = CardText(
            "$appLabel is closed for $closedMinutes min",
            if (fromPicture) "The picture check saw nudity." else "An adult-content label was on screen.",
        )

        /** For the engine's one-line messages: the first sentence is the title. */
        fun of(message: String): CardText {
            val end = message.indexOf(". ")
            return if (end < 0) {
                CardText(message.removeSuffix("."))
            } else {
                CardText(message.substring(0, end), message.substring(end + 2))
            }
        }
    }
}
