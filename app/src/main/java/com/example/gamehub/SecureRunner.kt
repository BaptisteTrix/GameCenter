package com.example.gamehub

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Assistant « Appliquer et sécuriser ». Vit dans un ViewModel : une rotation de l'écran ne l'interrompt pas,
 * sinon les options développeur resteraient activées.
 */
class SecureRunner(app: Application) : AndroidViewModel(app) {
    var isOpen by mutableStateOf(false)
        private set
    var title by mutableStateOf(DEFAULT_TITLE)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var running by mutableStateOf(false)
        private set
    private var cleanup = false

    /** Ouvre l'assistant complet (l'utilisateur appuie ensuite sur « Lancer »). */
    fun open() {
        if (!running) { title = DEFAULT_TITLE; status = null; cleanup = false }
        isOpen = true
    }

    /** Ouvre l'assistant et remet tout de suite à zéro l'appli retirée. */
    fun openCleanup(label: String, store: Store) {
        isOpen = true
        if (running) return
        title = "Nettoyage de $label"
        status = "Démarrage…"
        cleanup = true
        start(store)
    }

    fun close() { if (!running) isOpen = false }

    /**
     * cleanup = false : « Appliquer et sécuriser » (réapplique tout, coupe toujours les options dev).
     * cleanup = true  : après retrait d'une appli — remet seulement celle-ci par défaut, ne touche pas aux autres,
     *                   et ne coupe les options dev que si c'est GameHub qui les a allumées.
     */
    fun start(store: Store) {
        if (running) return
        running = true
        val cleanup = cleanup
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            var enabledByUs = false
            try {
                // 1. Autorisation unique (nécessite Shizuku une première fois).
                if (!DevMode.hasPermission(ctx)) {
                    if (Shell.available()) withContext(Dispatchers.IO) { DevMode.grantPermission(ctx) }
                    if (!DevMode.hasPermission(ctx)) {
                        status = "Configuration unique : démarre Shizuku, autorise GameHub, puis relance."
                        return@launch
                    }
                }
                // 2. Options développeur ON, puis attente de Shizuku.
                if (!Shell.available()) {
                    status = "Activation des options développeur…"
                    enabledByUs = true
                    DevMode.set(ctx, true)
                    delay(1500)
                    if (Shell.state() == ShizukuState.NO_PERMISSION) {
                        try { Shizuku.requestPermission(1) } catch (_: Throwable) {}
                    } else if (Shell.state() == ShizukuState.NOT_RUNNING) {
                        status = "Ouvre Shizuku et appuie sur Start (j'attends jusqu'à 90 s)…"
                        Controller.open(ctx, "moe.shizuku.privileged.api")
                    }
                    var waited = 0
                    while (!Shell.available() && waited < 90) { delay(1000); waited++ }
                    if (!Shell.available()) {
                        status = "Shizuku n'a pas démarré. Les options développeur sont restées activées : " +
                            "réessaie, ou coupe-les à la main."
                        return@launch
                    }
                    // Revient sur GameHub.
                    ctx.startActivity(
                        Intent(ctx, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                }
                // 3. Travail avec Shizuku.
                if (cleanup) {
                    status = "Remise à zéro de l'appli retirée…"
                    withContext(Dispatchers.IO) { flushResets(store) }  // les autres applis ne sont pas touchées
                } else {
                    val apps = store.load()
                    status = "Application des réglages (${apps.size})…"
                    withContext(Dispatchers.IO) { flushResets(store); apps.forEach { Controller.apply(store, it) } }
                }
                // 4. Options développeur OFF.
                if (!cleanup || enabledByUs) {
                    status = "Désactivation des options développeur…"
                    delay(500)
                    DevMode.set(ctx, false)
                }
                status = if (cleanup) "Terminé ✓ L'appli retirée est remise à zéro, les autres sont inchangées."
                    else "Terminé ✓ Réglages appliqués, options développeur coupées. Tu peux ouvrir ta banque."
            } catch (e: CancellationException) {
                // GameHub est fermé pour de bon : ne pas laisser activé ce qu'on a allumé.
                if (enabledByUs) try { DevMode.set(ctx, false) } catch (_: Exception) {}
                throw e
            } catch (e: Exception) {
                status = "Erreur : ${e.message ?: e.javaClass.simpleName}" +
                    if (DevMode.isOn(ctx)) "\nLes options développeur sont encore activées : relance, ou coupe-les à la main." else ""
            } finally {
                running = false
            }
        }
    }

    private companion object { const val DEFAULT_TITLE = "Appliquer et sécuriser" }
}
