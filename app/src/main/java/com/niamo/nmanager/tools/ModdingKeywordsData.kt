package com.niamo.nmanager.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class KeywordCategory(val title: String) {
    VIP_PREMIUM("VIP & Premium"),
    PRO("Pro"),
    SUBSCRIPTION("Subscription"),
    PURCHASE_PAID("Purchase & Paid"),
    AD_FREE("Ad-Free & Ad Removed"),
    UNLOCKED_FEATURES("Unlocked & Features"),
    CUSTOM("Custom")
}

data class ModdingKeywordEntry(
    val id: String,
    val keyword: String,
    val category: KeywordCategory,
    val isCustom: Boolean = false
) {
    val displayWithFake: String get() = "$keyword (Fake)"
}

object ModdingKeywordsData {
    private fun entriesFor(cat: KeywordCategory, words: List<String>): List<ModdingKeywordEntry> =
        words.map { w -> ModdingKeywordEntry(id = "${cat.name.lowercase()}:$w", keyword = w, category = cat, isCustom = false) }

    val BUILT_IN_KEYWORDS: List<ModdingKeywordEntry> by lazy {
        entriesFor(
            KeywordCategory.VIP_PREMIUM,
            listOf(
                "isvip", "is_vip", "isVip", "IsVip", "IS_VIP",
                "vipuser", "vip_user", "vipUser", "VipUser",
                "alreadyvip", "already_vip", "alreadyVip",
                "hasvip", "has_vip", "hasVip",
                "checkvip", "check_vip", "checkVip",
                "getvip", "get_vip", "getVip",
                "setvip", "set_vip", "setVip",
                "vipstatus", "vip_status", "vipStatus",
                "vipmember", "vip_member", "vipMember",
                "vipactive", "vip_active", "vipActive",
                "ispremium", "is_premium", "isPremium", "IsPremium", "IS_PREMIUM",
                "ispremiumuser", "ispremium_user", "is_premium_user", "isPremiumUser",
                "alreadypremium", "already_premium", "alreadyPremium",
                "haspremium", "has_premium", "hasPremium",
                "checkpremium", "check_premium", "checkPremium",
                "getpremium", "get_premium", "getPremium",
                "setpremium", "set_premium", "setPremium",
                "gopremium", "go_premium", "goPremium",
                "premiumstatus", "premium_status", "premiumStatus",
                "premiummember", "premium_member", "premiumMember",
                "premiumactive", "premium_active", "premiumActive",
                "premiumuser", "premium_user", "premiumUser",
                "premiumaccount", "premium_account", "premiumAccount"
            )
        ) + entriesFor(
            KeywordCategory.PRO,
            listOf(
                "ispro", "is_pro", "isPro", "IsPro", "IS_PRO",
                "isprouser", "ispro_user", "is_pro_user", "isProUser",
                "prouser", "pro_user", "proUser",
                "alreadypro", "already_pro", "alreadyPro",
                "haspro", "has_pro", "hasPro",
                "checkpro", "check_pro", "checkPro",
                "getpro", "get_pro", "getPro",
                "setpro", "set_pro", "setPro",
                "gopro", "go_pro", "goPro",
                "prostatus", "pro_status", "proStatus",
                "promember", "pro_member", "proMember",
                "proactive", "pro_active", "proActive",
                "proversion", "pro_version", "proVersion",
                "isproversion", "is_pro_version", "isProVersion",
                "proaccount", "pro_account", "proAccount",
                "profeatures", "pro_features", "proFeatures",
                "unlockpro", "unlock_pro", "unlockPro",
                "upgradepro", "upgrade_pro", "upgradePro"
            )
        ) + entriesFor(
            KeywordCategory.SUBSCRIPTION,
            listOf(
                "issubscribed", "is_subscribed", "isSubscribed", "IsSubscribed", "IS_SUBSCRIBED",
                "subscribepro", "subscribe_pro", "subscribePro", "SubscribePro",
                "subscriberpro", "subscriber_pro", "subscriberPro", "SubscriberPro",
                "issubscriber", "is_subscriber", "isSubscriber",
                "hassubscription", "has_subscription", "hasSubscription",
                "hasactivesubscription", "has_active_subscription", "hasActiveSubscription",
                "issubscriptionactive", "is_subscription_active", "isSubscriptionActive",
                "subscriptionactive", "subscription_active", "subscriptionActive",
                "checksubscription", "check_subscription", "checkSubscription",
                "getsubscription", "get_subscription", "getSubscription",
                "subscriptionstatus", "subscription_status", "subscriptionStatus",
                "issubactive", "is_sub_active", "isSubActive",
                "hassub", "has_sub", "hasSub",
                "substatus", "sub_status", "subStatus",
                "subactive", "sub_active", "subActive",
                "isyearly", "is_yearly", "isYearly",
                "ismonthly", "is_monthly", "isMonthly",
                "islifetime", "is_lifetime", "isLifetime",
                "haslifetime", "has_lifetime", "hasLifetime",
                "isannual", "is_annual", "isAnnual",
                "istrial", "is_trial", "isTrial",
                "isfreetrial", "is_free_trial", "isFreeTrial",
                "intrial", "in_trial", "inTrial",
                "trialactive", "trial_active", "trialActive"
            )
        ) + entriesFor(
            KeywordCategory.PURCHASE_PAID,
            listOf(
                "ispurchased", "is_purchased", "isPurchased", "IsPurchased", "IS_PURCHASED",
                "haspurchased", "has_purchased", "hasPurchased",
                "alreadypurchased", "already_purchased", "alreadyPurchased",
                "ispaid", "is_paid", "isPaid", "IsPaid",
                "ispaiduser", "is_paid_user", "isPaidUser",
                "ispaidmember", "is_paid_member", "isPaidMember",
                "ispaidversion", "is_paid_version", "isPaidVersion",
                "paiduser", "paid_user", "paidUser",
                "paidstatus", "paid_status", "paidStatus",
                "checkpurchase", "check_purchase", "checkPurchase",
                "verifypurchase", "verify_purchase", "verifyPurchase",
                "isbuy", "is_buy", "isBuy",
                "isbought", "is_bought", "isBought",
                "hasbought", "has_bought", "hasBought",
                "isowned", "is_owned", "isOwned",
                "alreadyowned", "already_owned", "alreadyOwned",
                "purchaseverified", "purchase_verified", "purchaseVerified",
                "isbillingok", "is_billing_ok", "isBillingOk"
            )
        ) + entriesFor(
            KeywordCategory.AD_FREE,
            listOf(
                "adremoved", "ad_removed", "adRemoved",
                "adsremoved", "ads_removed", "adsRemoved",
                "removedads", "removed_ads", "removedAds",
                "removeads", "remove_ads", "removeAds",
                "isadfree", "is_ad_free", "isAdFree",
                "isadsfree", "is_ads_free", "isAdsFree",
                "adfree", "ad_free", "adFree",
                "noads", "no_ads", "noAds",
                "hasnoads", "has_no_ads", "hasNoAds",
                "isadremoved", "is_ad_removed", "isAdRemoved",
                "isadsremoved", "is_ads_removed", "isAdsRemoved",
                "shouldshowads", "should_show_ads", "shouldShowAds",
                "showads", "show_ads", "showAds",
                "canloadads", "can_load_ads", "canLoadAds",
                "disableads", "disable_ads", "disableAds",
                "hideads", "hide_ads", "hideAds"
            )
        ) + entriesFor(
            KeywordCategory.UNLOCKED_FEATURES,
            listOf(
                "unlocked", "isunlocked", "is_unlocked", "isUnlocked", "IsUnlocked",
                "allunlocked", "all_unlocked", "allUnlocked",
                "isallunlocked", "is_all_unlocked", "isAllUnlocked",
                "featuresunlocked", "features_unlocked", "featuresUnlocked",
                "prounlocked", "pro_unlocked", "proUnlocked",
                "premiumunlocked", "premium_unlocked", "premiumUnlocked",
                "vipunlocked", "vip_unlocked", "vipUnlocked",
                "isfullversion", "is_full_version", "isFullVersion",
                "fullversion", "full_version", "fullVersion",
                "hasfullaccess", "has_full_access", "hasFullAccess",
                "isfullaccess", "is_full_access", "isFullAccess",
                "islicensed", "is_licensed", "isLicensed",
                "haslicense", "has_license", "hasLicense",
                "isplus", "is_plus", "isPlus",
                "isgold", "is_gold", "isGold",
                "isplatinum", "is_platinum", "isPlatinum",
                "isdiamond", "is_diamond", "isDiamond",
                "iselite", "is_elite", "isElite",
                "ismember", "is_member", "isMember",
                "isactivated", "is_activated", "isActivated",
                "isentitled", "is_entitled", "isEntitled",
                "hasentitlement", "has_entitlement", "hasEntitlement",
                "isexpired", "is_expired", "isExpired",
                "iswatermarkremoved", "is_watermark_removed", "isWatermarkRemoved",
                "nowatermark", "no_watermark", "noWatermark",
                "haswatermark", "has_watermark", "hasWatermark",
                "removewatermark", "remove_watermark", "removeWatermark"
            )
        )
    }

    fun formatSingleCopy(entry: ModdingKeywordEntry): String = entry.displayWithFake

    fun formatNumberedList(items: List<Pair<Int, ModdingKeywordEntry>>): String =
        items.joinToString("\n") { (number, entry) -> "$number. ${entry.displayWithFake}" }

    fun encodeCustomKeywords(list: List<ModdingKeywordEntry>): String = buildJsonArray {
        list.forEach { e ->
            add(buildJsonObject {
                put("id", e.id)
                put("k", e.keyword)
                put("c", e.category.name)
            })
        }
    }.toString()

    fun decodeCustomKeywords(json: String?): List<ModdingKeywordEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapIndexedNotNull { i, el ->
                val o = el as? JsonObject ?: return@mapIndexedNotNull null
                val word = o["k"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) ?: return@mapIndexedNotNull null
                val cat = o["c"]?.jsonPrimitive?.contentOrNull?.let { name ->
                    runCatching { KeywordCategory.valueOf(name) }.getOrNull()
                } ?: KeywordCategory.CUSTOM
                ModdingKeywordEntry(
                    id = o["id"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "custom_$i",
                    keyword = word,
                    category = cat,
                    isCustom = true
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeIds(ids: List<String>): String = buildJsonArray {
        ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
    }.toString()

    fun decodeIds(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }
}
