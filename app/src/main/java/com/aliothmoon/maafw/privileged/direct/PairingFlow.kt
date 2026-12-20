package com.aliothmoon.maafw.privileged.direct

import com.aliothmoon.maafw.R

internal enum class PairingStage {
    Idle, Opening, Code, CodeWithPort, Pairing, Connecting, ConnectionPort, Blocked, Failed, Expired;

    val acceptsInput get() = this == Code || this == CodeWithPort || this == ConnectionPort
    val active get() = acceptsInput || this == Opening || this == Pairing || this == Connecting
}

// Deliberately not a data class. Never render a transient reply in logs or in a saved UI state.
internal class PairingReply(val code: String, val pairPort: Int? = null, val connectPort: Int? = null)

private val separator = Regex("[ \\t\\u3000:：,，]+")

internal fun parseReply(stage: PairingStage, value: CharSequence?): PairingReply? {
    if (!stage.acceptsInput || value == null || value.length !in 1..32) return null
    val text = value.toString().trim()
    if (stage == PairingStage.ConnectionPort) {
        return localPort(text)?.let { PairingReply("", connectPort = it) }
    }
    val parts = text.split(separator, limit = 3)
    if (parts.size > 2 || !validPairCode(parts[0])) return null
    if (parts.size == 1) return if (stage == PairingStage.Code) PairingReply(parts[0]) else null
    return PairingReply(parts[0], pairPort = localPort(parts[1]) ?: return null)
}

internal fun PairingStage.inputHelp() = when (this) {
    PairingStage.CodeWithPort -> R.string.direct_pair_port_missing
    PairingStage.ConnectionPort -> R.string.direct_need_port
    else -> R.string.direct_code_format
}

internal fun DirectResult.retryStage(previous: PairingStage): PairingStage? = when (this) {
    DirectResult.PairPortMissing, DirectResult.PortConflict -> PairingStage.CodeWithPort
    DirectResult.PairClosed, DirectResult.PairFailed -> previous
    DirectResult.ConnectPortMissing, DirectResult.ConnectionFailed -> PairingStage.ConnectionPort
    DirectResult.Connected, DirectResult.Cancelled, DirectResult.BridgeMissing, DirectResult.Unsupported,
    DirectResult.PermissionMissing, DirectResult.WifiMissing, DirectResult.Restricted, DirectResult.RecoveryTimeout -> null
}
