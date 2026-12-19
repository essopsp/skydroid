package app.skydroid.agent

/** A task stopped because the person took over, the target changed, or Stop was pressed. */
class PausedException(message: String) : Exception(message)

/** A single action could not be done. The message is shown to the person. */
class ActionException(message: String) : Exception(message)
