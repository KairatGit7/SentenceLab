package org.sentencelab.ai

import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import org.sentencelab.domain.ReviewLanguage

data class ChatGptProfile(val id: String, val label: String, val connected: Boolean)
data class ChatGptState(
    val loaded: Boolean = false,
    val accounts: List<ChatGptProfile> = emptyList(),
    val active: String? = null,
    val connected: Boolean = false,
    val planEnabled: Boolean = false,
    val model: String = "",
    val models: List<ChatGptModel> = emptyList(),
    val language: ReviewLanguage = ReviewLanguage.ENGLISH,
    val busy: Boolean = false,
    val error: AiFailure? = null,
    val welcome: Boolean = false,
    val revocationUnconfirmed: Boolean = false,
)

/** Serializes credential rotation and account changes; observable state never contains tokens. */
@Singleton
class ChatGptAccount @Inject constructor(private val store: ChatGptStore, private val oauth: ChatGptOAuth, private val http: ChatGptHttp) {
    private val lock = Mutex()
    private val mutable = MutableStateFlow(ChatGptState())
    val state = mutable.asStateFlow()

    suspend fun load() = action { publish(withContext(Dispatchers.IO) { store.load() }) }

    suspend fun resetUnreadableStorage() = action {
        withContext(Dispatchers.IO) { store.clear() }
        publish(withContext(Dispatchers.IO) { store.load() })
        mutable.update { it.copy(revocationUnconfirmed = true) }
    }

    suspend fun signIn(id: String?, open: (URI) -> Unit) = action {
        val saved = withContext(Dispatchers.IO) { store.load() }
        if (id == null && saved.accounts.size >= 8) throw AiException(AiFailure.CONFIGURATION)
        val previous = id?.let { key -> saved.accounts.single { it.clientId == key } }
        val account = oauth.signIn(saved.hostId, previous, open)
        if (saved.accounts.any { it.clientId == account.clientId && it.subject != account.subject }) throw AiException(AiFailure.SIGN_IN)
        val next = saved.copy(accounts = saved.accounts.filterNot { it.clientId == account.clientId } + account, active = account.clientId)
        save(next)
        publish(next, welcome = !saved.welcomed && ChatGptProtocol.PLAN_SCOPE in account.scopes)
        if (ChatGptProtocol.PLAN_SCOPE in account.scopes) fetchModels(next)
    }

    suspend fun select(id: String) = action {
        val saved = withContext(Dispatchers.IO) { store.load() }
        require(saved.accounts.any { it.clientId == id })
        save(saved.copy(active = id)).also { publish(it) }
    }

    suspend fun configure(model: String? = null, language: ReviewLanguage? = null) = action {
        val saved = withContext(Dispatchers.IO) { store.load() }
        if (model != null && mutable.value.models.none { it.id == model }) throw AiException(AiFailure.CONFIGURATION)
        val next = saved.copy(language = language ?: saved.language,
            accounts = saved.accounts.map { if (it.clientId == saved.active && model != null) it.copy(model = model) else it })
        save(next)
        publish(next, models = mutable.value.models)
    }

    suspend fun dismissWelcome() = action {
        save(withContext(Dispatchers.IO) { store.load() }.copy(welcomed = true))
        mutable.update { it.copy(welcome = false) }
    }

    suspend fun refreshModels() = action { fetchModels(withContext(Dispatchers.IO) { store.load() }) }

    private suspend fun fetchModels(saved: ChatGptSaved) {
        val account = authorized(saved)
        val models = ChatGptProtocol.models(http.json("${ChatGptProtocol.RESOURCE}/models", token = account.accessToken))
        val current = withContext(Dispatchers.IO) { store.load() }
        val selected = account.model.takeIf { key -> models.any { it.id == key } } ?: models.first().id
        val next = current.copy(accounts = current.accounts.map { if (it.clientId == account.clientId) it.copy(model = selected) else it })
        save(next)
        publish(next, models = models, welcome = mutable.value.welcome)
    }

    /** Requests are made only for a user-confirmed, unchanged account/model/language snapshot. */
    suspend fun answer(expected: ChatGptState, instructions: String, messages: List<TutorMessage>): String = lock.withLock {
        val saved = withContext(Dispatchers.IO) { store.load() }
        val account = saved.accounts.singleOrNull { it.clientId == saved.active } ?: throw AiException(AiFailure.REAUTHENTICATE)
        if (account.clientId != expected.active || account.model != expected.model || saved.language != expected.language) throw AiException(AiFailure.CONFIGURATION)
        val current = authorized(saved)
        withTimeout(120_000) { http.answer(current.accessToken, current.model, instructions, messages) }
    }

    suspend fun signOut() = action {
        val saved = withContext(Dispatchers.IO) { store.load() }
        val account = saved.accounts.singleOrNull { it.clientId == saved.active } ?: return@action
        var confirmed = account.refreshToken.isEmpty()
        try {
            if (!confirmed) {
                val discovery = http.json(ChatGptProtocol.DISCOVERY)
                val endpoint = discovery.getValue("revocation_endpoint").jsonPrimitive.content
                val uri = URI(endpoint)
                require(uri.scheme == "https" && uri.host == "auth.openai.com" && uri.port == -1 && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
                http.revoke(endpoint, mapOf("token" to account.refreshToken, "token_type_hint" to "refresh_token", "client_id" to account.clientId))
                confirmed = true
            }
        } catch (error: CancellationException) { throw error } catch (_: Exception) { /* Clear locally and report unconfirmed revocation. */ }
        val next = saved.copy(accounts = saved.accounts.map { if (it.clientId == account.clientId) it.signedOut() else it })
        save(next)
        publish(next)
        mutable.update { it.copy(revocationUnconfirmed = !confirmed) }
    }

    private suspend fun authorized(saved: ChatGptSaved): ChatGptRegistration {
        val account = saved.accounts.singleOrNull { it.clientId == saved.active } ?: throw AiException(AiFailure.REAUTHENTICATE)
        if (account.accessToken.isEmpty()) throw AiException(AiFailure.REAUTHENTICATE)
        if (ChatGptProtocol.PLAN_SCOPE !in account.scopes) throw AiException(AiFailure.PLAN_PERMISSION)
        if (account.expiresAt > System.currentTimeMillis() + 60_000) return account
        try {
            val tokens = http.json(ChatGptProtocol.TOKEN, form = mapOf("grant_type" to "refresh_token",
                "client_id" to account.clientId, "refresh_token" to account.refreshToken, "resource" to ChatGptProtocol.RESOURCE))
            // Refresh responses may omit unchanged fields; never replace identity from an unverified token.
            val merged = JsonObject(tokens.toMutableMap().apply {
                if (!containsKey("refresh_token")) put("refresh_token", JsonPrimitive(account.refreshToken))
                if (!containsKey("scope")) put("scope", JsonPrimitive(account.scopes.joinToString(" ")))
            })
            val next = oauth.registration(merged, account.clientId, ChatGptIdentity(account.subject, account.email), account.idToken, account.model)
            withContext(NonCancellable + Dispatchers.IO) { store.save(saved.copy(accounts = saved.accounts.map { if (it.clientId == next.clientId) next else it })) }
            if (ChatGptProtocol.PLAN_SCOPE !in next.scopes) {
                publish(saved.copy(accounts = saved.accounts.map { if (it.clientId == next.clientId) next else it }), models = mutable.value.models)
                throw AiException(AiFailure.PLAN_PERMISSION)
            }
            return next
        } catch (error: AiException) {
            if (error.failure == AiFailure.REAUTHENTICATE) {
                val next = saved.copy(accounts = saved.accounts.map { if (it.clientId == account.clientId) it.signedOut() else it })
                save(next); publish(next)
            }
            throw error
        }
    }

    private suspend fun save(value: ChatGptSaved): ChatGptSaved {
        withContext(Dispatchers.IO) { store.save(value) }
        return value
    }

    private fun publish(saved: ChatGptSaved, models: List<ChatGptModel> = emptyList(), welcome: Boolean = false) {
        val account = saved.accounts.singleOrNull { it.clientId == saved.active }
        mutable.value = ChatGptState(loaded = true, accounts = saved.accounts.map {
            ChatGptProfile(it.clientId, "${it.email.ifBlank { "ChatGPT account" }} · ${it.clientId.takeLast(6)}", it.accessToken.isNotEmpty())
        }, active = saved.active, connected = !account?.accessToken.isNullOrEmpty(),
            planEnabled = account?.scopes?.contains(ChatGptProtocol.PLAN_SCOPE) == true,
            model = account?.model.orEmpty(), models = models, language = saved.language, busy = mutable.value.busy, welcome = welcome)
    }

    private suspend fun action(block: suspend () -> Unit) = lock.withLock {
        mutable.update { it.copy(busy = true, error = null, revocationUnconfirmed = false) }
        try { withTimeout(6 * 60_000L) { block() } }
        catch (_: TimeoutCancellationException) { mutable.update { it.copy(error = AiFailure.NETWORK) } }
        catch (error: CancellationException) { throw error }
        catch (error: AiException) { mutable.update { it.copy(loaded = true, error = error.failure) } }
        catch (_: Exception) { mutable.update { it.copy(loaded = true, error = AiFailure.SIGN_IN) } }
        finally { mutable.update { it.copy(busy = false) } }
    }
}
