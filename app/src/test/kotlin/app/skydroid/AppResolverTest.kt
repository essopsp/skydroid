package app.skydroid

import app.skydroid.device.AppResolveResult
import app.skydroid.device.AppResolver
import app.skydroid.device.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppResolverTest {

    private fun app(pkg: String, label: String) = LaunchableApp(pkg, "$pkg.Main", label)

    private val installed = listOf(
        app("com.android.chrome", "Chrome"),
        app("com.android.camera", "Camera"),
        app("com.whatsapp", "واتساب"),
        app("com.facebook.katana", "فيسبوك"),
        app("com.facebook.orca", "Messenger"),
        app("com.instagram.android", "Instagram"),
        app("com.twitter.android", "X"),
        app("com.example.notes", "Notes"),
        app("com.example.notes2", "Notes"),
        app("com.example.bank", "مصرفي"),
    )

    private fun found(query: String): LaunchableApp {
        val result = AppResolver.resolve(query, installed)
        assertTrue("Expected Found for '$query' but was $result", result is AppResolveResult.Found)
        return (result as AppResolveResult.Found).app
    }

    @Test
    fun resolvesLocalizedLabelsByKnownNames() {
        assertEquals("com.whatsapp", found("whatsapp").packageName)
        assertEquals("com.whatsapp", found("WhatsApp").packageName)
        assertEquals("com.whatsapp", found("واتساب").packageName)
        assertEquals("com.facebook.katana", found("facebook").packageName)
        assertEquals("com.facebook.katana", found("فيسبوك").packageName)
        assertEquals("com.facebook.katana", found("فيس بوك").packageName)
        assertEquals("com.facebook.orca", found("messenger").packageName)
        assertEquals("com.instagram.android", found("instagram").packageName)
        assertEquals("com.twitter.android", found("twitter").packageName)
    }

    @Test
    fun resolvesLocalizedLabelWithoutAlias() {
        assertEquals("com.example.bank", found("مصرفي").packageName)
        // Arabic letter variants normalize: ى -> ي
        assertEquals("com.example.bank", found("مصرفى").packageName)
    }

    @Test
    fun supportsPackageVariants() {
        val business = listOf(app("com.whatsapp.w4b", "WhatsApp Business"))
        assertEquals("com.whatsapp.w4b", (AppResolver.resolve("whatsapp", business) as AppResolveResult.Found).app.packageName)
        assertEquals("com.whatsapp.w4b", (AppResolver.resolve("whatsapp business", business) as AppResolveResult.Found).app.packageName)

        val lite = listOf(app("com.facebook.lite", "Facebook Lite"))
        assertEquals("com.facebook.lite", (AppResolver.resolve("facebook", lite) as AppResolveResult.Found).app.packageName)
    }

    @Test
    fun trimsAppSuffixAndPoliteness() {
        assertEquals("com.android.chrome", found("my Chrome app").packageName)
        assertEquals("com.android.camera", found("the camera application").packageName)
    }

    @Test
    fun ambiguousAndUnknownAppsAskRatherThanGuess() {
        val result = AppResolver.resolve("notes", installed)
        assertTrue(result is AppResolveResult.Ambiguous)
        assertEquals(2, (result as AppResolveResult.Ambiguous).candidates.size)

        assertTrue(AppResolver.resolve("snapchat", installed) is AppResolveResult.NotFound)
        assertTrue(AppResolver.resolve("whatsapp open facebook", installed) is AppResolveResult.NotFound)
    }
}
