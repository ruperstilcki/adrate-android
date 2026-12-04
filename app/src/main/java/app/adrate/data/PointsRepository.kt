package app.adrate.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Points history and ad pauses bought with points (SPEC §9, §10.3). */
class PointsRepository(private val client: SupabaseClient) {

    suspend fun history(limit: Long = 200): List<LedgerEntry> =
        client.from("points_ledger").select {
            order("id", Order.DESCENDING)
            limit(limit)
        }.decodeList<LedgerEntry>()

    /** [option] is "1h" or "24h"; the price comes from the server config. */
    suspend fun buyPause(option: String): PauseResult =
        client.postgrest.rpc("buy_ad_pause", OptionParam(option)).decodeAs<PauseResult>()

    @Serializable
    private data class OptionParam(@SerialName("p_option") val option: String)
}

/** Public app configuration (one row), refreshed at start and after admin edits. */
class AppConfigRepository(private val client: SupabaseClient) {
    private val state = kotlinx.coroutines.flow.MutableStateFlow(AppConfig())
    val config: kotlinx.coroutines.flow.StateFlow<AppConfig> = state

    suspend fun refresh(): AppConfig =
        client.from("app_config").select().decodeSingle<AppConfig>().also { state.value = it }

    /** Admin only (RLS): writes every public setting at once. */
    suspend fun save(config: AppConfig) {
        client.from("app_config").update(config) { filter { eq("id", 1) } }
        refresh()
    }
}
