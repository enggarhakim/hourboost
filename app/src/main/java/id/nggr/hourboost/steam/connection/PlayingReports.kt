package id.nggr.hourboost.steam.connection

import `in`.dragonbra.javasteam.base.IPacketMsg
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.steam.handlers.ClientMsgHandler
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.PlayingSessionStateCallback

/**
 * Delivers Steam's reports about other devices that play on this account.
 *
 * In JavaSteam 1.8.0 two message types share the number 9600. An incoming message gets the name of
 * the first one, which SteamUser does not know, so it drops every report. Once JavaSteam tells them
 * apart, SteamUser handles the message itself and this class has nothing left to do.
 */
internal class PlayingReports : ClientMsgHandler() {
    override fun handleMsg(packetMsg: IPacketMsg) {
        if (packetMsg.msgType == EMsg.ClientConcurrentSessionsBase) {
            client.postCallback(PlayingSessionStateCallback(packetMsg))
        }
    }
}
