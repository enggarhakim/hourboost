package id.nggr.hourboost.steam.library

import `in`.dragonbra.javasteam.enums.EBillingType
import `in`.dragonbra.javasteam.steam.handlers.steamapps.License
import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSProductInfo
import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest
import `in`.dragonbra.javasteam.steam.handlers.steamapps.SteamApps
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds out which games each license of the account contains. Steam sends the licenses with
 * their dates after the logon, but the content of a package has to be asked for.
 */
internal class PackageRequest {

    private class Content(val free: Boolean, val appIds: List<Int>)

    /** Packages hardly ever change, so each one is requested once per app start. */
    private val known = ConcurrentHashMap<Int, Content>()

    suspend fun run(client: SteamClient, licenses: List<License>): List<OwnedPackage> {
        val apps = client.getHandler(SteamApps::class.java)
            ?: throw IllegalStateException("App information is not available")
        val missing = licenses.distinctBy { it.packageID }.filter { !known.containsKey(it.packageID) }
        for (batch in missing.chunked(BATCH_SIZE)) {
            val requests = batch.map { PICSRequest(it.packageID, it.accessToken) }
            val answer = client.ask { apps.picsGetProductInfo(emptyList(), requests).await() }
            for (page in answer.results) {
                for ((id, info) in page.packages) known[id] = read(info)
            }
        }
        return licenses.mapNotNull { license ->
            known[license.packageID]?.let {
                OwnedPackage(license.timeCreated.time / 1000, it.free, it.appIds)
            }
        }
    }

    private fun read(info: PICSProductInfo) = Content(
        free = info.keyValues["billingtype"].asInteger(UNKNOWN) in FREE,
        appIds = info.keyValues["appids"].children.map { it.asInteger() }.filter { it > 0 },
    )

    private companion object {
        const val BATCH_SIZE = 250
        const val UNKNOWN = -1
        val FREE = setOf(
            EBillingType.NoCost.code(),
            EBillingType.FreeOnDemand.code(),
            EBillingType.FreeCommercialLicense.code(),
        )
    }
}
