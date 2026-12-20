package app.skydroid.agent

/**
 * Only explicit conversation cues skip the normal screen path, mirroring
 * SkyDroid's conversation.js. A visual question or an action request always
 * goes through the screen.
 */
object FollowUps {

    private val followUps = listOf(
        Regex("^(?:what|which (?:one|option|name)) did (?:i|you|we) (?:just |originally )?(?:say|ask|mean|mention|choose|pick|recommend|call|decide|discuss)\\b"),
        Regex("^what (?:was|were) (?:my|your|our) (?:last|previous|original|first) (?:answer|question|message|choice)\\b"),
        Regex("^(?:what were we (?:talking about|discussing)|do you remember what (?:i|we) (?:said|asked|discussed))\\b"),
        Regex("^(?:can you )?(?:repeat|rephrase|explain|summarize) (?:that answer|your (?:last |previous )?(?:answer|reply)|our conversation)\\b"),
        Regex("^(?:(?:no|actually|sorry)[, ]+)?(?:i (?:meant|was (?:asking|talking) about|had that backwards)|that(?:'s| is) not what i (?:meant|asked)|you misunderstood (?:me|my question))\\b"),
        Regex("^why (?:did you |do you (?:keep )?)(?:misunderstand|misread) (?:me|my question)\\b"),
    )

    private val visual = Regex(
        "\\b(?:screen|screenshot|display|visible|selected|highlighted|window|tab|page|link|button|dialog|menu|field|panel|cursor|icon|sidebar|error|heading|document|image|on the (?:left|right))\\b",
    )
    private val action = Regex(
        "\\b(?:click|press|select|open|close|launch|switch|scroll|type|copy|paste|move|drag|search|show|point|read|send|save|delete|run|play|do it|do that|try again|go to|bring up|navigate|take me|fill in|tap|swipe)\\b",
    )

    private val whitespace = Regex("\\s+")

    fun isFollowUp(text: String, hasHistory: Boolean): Boolean {
        if (!hasHistory) return false
        val question = text.trim().lowercase()
            .replace('’', '\'')
            .replace(whitespace, " ")
        if (visual.containsMatchIn(question)) return false
        if (action.containsMatchIn(question)) return false
        return followUps.any { it.containsMatchIn(question) }
    }
}
