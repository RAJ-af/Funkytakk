package com.example

/**
 * Centralized feature toggles for FunkyTalk.
 */
object FeatureFlags {
    /**
     * Master kill-switch for Stickers across Chat Picker, Funky Store, and Card Workshop Packs.
     * Kept disabled until the future KLIPY Supabase Edge Function backend is enabled.
     */
    const val STICKERS_ENABLED: Boolean = false
}
