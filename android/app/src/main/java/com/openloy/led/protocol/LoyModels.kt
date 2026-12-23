package com.openloy.led.protocol

import java.util.UUID

object LoyUuids {
    val SERVICE: UUID = UUID.fromString("0000FFF0-0000-1000-8000-00805F9B34FB")
    val NOTIFY: UUID = UUID.fromString("0000FFF1-0000-1000-8000-00805F9B34FB")
    val WRITE: UUID = UUID.fromString("0000FFF2-0000-1000-8000-00805F9B34FB")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
}

object LoyOpcodes {
    const val SET: Int = 0x02
    const val GET: Int = 0x03
    const val DOWNLOAD: Int = 0x07
    const val UPLOAD: Int = 0x06
    const val ACK_OK_ERR: Int = 0x82
    const val ACK_GET: Int = 0x83
    const val ACK_OK_ERR_ALT: Int = 0x84
}

object LoyTags {
    const val POWER: Int = 4
    const val LIGHT: Int = 6
    const val DEV_INFO: Int = 10
    const val PARAM_IO: Int = 23
    const val PARAM_DEV: Int = 27
    const val SYNC: Int = 37
    const val PGM_FLICKER: Int = 45
    const val ROTATE: Int = 47
    const val GAME: Int = 48
    const val RT_DRAW: Int = 50
    const val ANI_NUM: Int = 51
    const val TELECONTROL: Int = 52
    const val PGM_KEY: Int = 53
    const val PGM_PLAY: Int = 54
    const val PWD: Int = 55
    const val GLOBAL_ANI: Int = 56
    const val CHANNEL_COLOR: Int = 57
    const val MIRROR: Int = 58
    const val SENSOR: Int = 62
}

enum class GameOpt(val code: Int) {
    LEFT(37),
    UP(38),
    RIGHT(39),
    DOWN(40),
    START(115),
    PAUSE(112),
    DONE(100),
    EXIT(101)
}

enum class GameId(val id: Int, val label: String) {
    TETRIS(0, "Tetris"),
    SNAKE(1, "Snake"),
    GRAFFITI(16, "Graffiti")
}

data class DevInfo(
    val idDev: String,
    val version: String,
    val model: String,
    val expend: String = "",
    val cid: String = ""
)

data class ParamDev(
    val width: Int,
    val height: Int,
    val typeColor: Int = 1,
    val gray: Int = 0
)

data class GameScore(
    val gameId: Int,
    val score: Long
)

sealed class LoyRxEvent {
    data class Ok(val sno: Int) : LoyRxEvent()
    data class Error(val sno: Int, val errCode: Int) : LoyRxEvent()
    data class DeviceInfoAck(val sno: Int, val info: DevInfo) : LoyRxEvent()
    data class ParamDevAck(val sno: Int, val param: ParamDev) : LoyRxEvent()
    data class PowerAck(val sno: Int, val isOn: Boolean) : LoyRxEvent()
    data class LightAck(val sno: Int, val value: Int) : LoyRxEvent()
    data class RotateAck(val sno: Int, val degrees: Int) : LoyRxEvent()
    data class MirrorAck(val sno: Int, val enabled: Boolean) : LoyRxEvent()
    data class GameScoreUpload(val sno: Int, val score: GameScore) : LoyRxEvent()
    data class UnknownTlv(val sno: Int, val opcode: Int, val raw: ByteArray) : LoyRxEvent()
}
