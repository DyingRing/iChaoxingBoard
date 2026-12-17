package cn.openwtu.ichaoxingboard.automation

import cn.openwtu.ichaoxingboard.data.InteractionRequest

class ManualRequired(message: String) : Exception(message)
class AwaitingSubmit(message: String) : Exception(message)
class HumanInteractionRequired(
    val kind: String,
    val url: String,
    val title: String,
    val detail: String,
    val taskId: String? = null,
    val jobId: Long? = null,
) : Exception(detail)

fun HumanInteractionRequired.toRequest(): InteractionRequest =
    InteractionRequest(
        id = System.nanoTime(), jobId = jobId, taskId = taskId, kind = kind, title = title,
        url = url, message = detail,
    )
