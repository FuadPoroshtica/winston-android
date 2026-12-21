package lo.cafe.winston.data.theme

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.util.UUID

/*
 * Port of Winston's theme model (`winston/models/WinstonTheme`). Field names match the iOS JSON keys, and the
 * Swift enums with associated values use Swift's synthesized Codable shape (`{"case":{"_0":…}}`), so theme files
 * exported by Winston for iOS can be imported unchanged. Every field has the default theme's value
 * (`winston/globals/defaultTheme.swift`) as its default, which mirrors the iOS decode fallbacks.
 */

@Serializable
data class ThemeColor(val hex: String = "000000", val alpha: Float = 1f)

@Serializable
data class ColorSchemes<T>(val light: T, val dark: T)

typealias SchemeColor = ColorSchemes<ThemeColor>

fun scheme(light: String, dark: String = light, lightAlpha: Float = 1f, darkAlpha: Float = lightAlpha): SchemeColor =
    ColorSchemes(ThemeColor(light, lightAlpha), ThemeColor(dark, darkAlpha))

@Serializable
data class ThemePadding(val horizontal: Float = 0f, val vertical: Float = 0f)

@Serializable(with = FontWeightSerializer::class)
enum class ThemeFontWeight { Light, Regular, Medium, Semibold, Bold }

@Serializable
data class ThemeText(
    val size: Float = 16f,
    val color: SchemeColor = Defaults.fontPrimary,
    val weight: ThemeFontWeight = ThemeFontWeight.Regular,
)

@Serializable
data class ThemeForegroundBG(
    val blurry: Boolean = false,
    val color: SchemeColor = Defaults.listSectionBG,
)

@Serializable(with = ThemeBGSerializer::class)
sealed interface ThemeBG {
    data class Color(val color: SchemeColor) : ThemeBG
    data class Img(val img: ColorSchemes<String>) : ThemeBG
}

@Serializable(with = UnseenTypeSerializer::class)
sealed interface UnseenType {
    data class Dot(val color: SchemeColor) : UnseenType
    data object Fade : UnseenType
}

@Serializable(with = LineTypeSerializer::class)
enum class LineType { Line, Fancy, No }

@Serializable
data class LineTheme(
    val style: LineType? = LineType.No,
    val thickness: Float = 0.5f,
    val color: SchemeColor = Defaults.dividerColor,
)

@Serializable
data class AvatarTheme(val size: Float = 30f, val cornerRadius: Float = 15f, val visible: Boolean = true)

@Serializable
data class BadgeTheme(
    val avatar: AvatarTheme = AvatarTheme(32f, 16f, true),
    val authorText: ThemeText = ThemeText(13f, scheme("000000", "FFFFFF", 0.7f), ThemeFontWeight.Semibold),
    val subColor: SchemeColor = scheme("0B84FE"),
    val flairText: ThemeText = ThemeText(12f, scheme("999999", "767676"), ThemeFontWeight.Bold),
    val flairBackground: SchemeColor = scheme("EEEEEE", "2C2C2C"),
    val statsText: ThemeText = ThemeText(12f, scheme("000000", "FFFFFF", 0.5f), ThemeFontWeight.Medium),
    val spacing: Float = 5f,
    val forceSubsAsTags: Boolean = false,
)

@Serializable
enum class PlaceholderImgType {
    @kotlinx.serialization.SerialName("winston") Winston,
    @kotlinx.serialization.SerialName("icon") Icon,
}

@Serializable
data class PlaceholderImg(
    val type: PlaceholderImgType = PlaceholderImgType.Winston,
    val color: SchemeColor = scheme("000000", "FFFFFF", 0.2f),
)

@Serializable
data class PostLinkTheme(
    val cornerRadius: Float = 20f,
    val mediaCornerRadius: Float = 12f,
    val innerPadding: ThemePadding = ThemePadding(16f, 14f),
    val outerHPadding: Float = 8f,
    val stickyPostBorderColor: LineTheme = LineTheme(null, 4f, scheme("2FD058", lightAlpha = 0.3f)),
    val titleText: ThemeText = ThemeText(16f, Defaults.fontPrimary, ThemeFontWeight.Medium),
    val bodyText: ThemeText = ThemeText(15f, scheme("000000", "FFFFFF", 0.75f), ThemeFontWeight.Regular),
    val linespacing: Float = 0f,
    val badge: BadgeTheme = BadgeTheme(),
    val verticalElementsSpacing: Float = 8f,
    val bg: ThemeForegroundBG = ThemeForegroundBG(false, Defaults.listSectionBG),
    val unseenType: UnseenType = UnseenType.Dot(scheme("4FFF85")),
    val unseenFadeOpacity: Float = 0.6f,
    val compactSelftextPostLinkPlaceholderImg: PlaceholderImg = PlaceholderImg(),
    val showDivider: Boolean = true,
)

@Serializable
data class SubPostsListTheme(
    val theme: PostLinkTheme = PostLinkTheme(),
    val spacing: Float = 16f,
    val divider: LineTheme = LineTheme(LineType.No, 6f, Defaults.listSectionBG),
    val bg: ThemeBG = ThemeBG.Color(Defaults.defaultBG),
    val stickyFilters: Boolean = false,
    val filterText: ThemeText = ThemeText(17f, scheme("000000"), ThemeFontWeight.Semibold),
    val filterPadding: ThemePadding = ThemePadding(6f, 8f),
    val filterOpacity: Float = 0.3f,
)

@Serializable
data class PostTheme(
    val padding: ThemePadding = ThemePadding(8f, 6f),
    val spacing: Float = 12f,
    val badge: BadgeTheme = BadgeTheme(),
    val bg: ThemeBG = ThemeBG.Color(Defaults.defaultBG),
    val commentsDistance: Float = 16f,
    val titleText: ThemeText = ThemeText(20f, Defaults.fontPrimary, ThemeFontWeight.Regular),
    val bodyText: ThemeText = ThemeText(15f, Defaults.fontPrimary, ThemeFontWeight.Regular),
    val linespacing: Float = 0f,
    val inlineFloatingPill: Boolean = false,
)

@Serializable
data class CommentTheme(
    val innerPadding: ThemePadding = ThemePadding(13f, 2f),
    val outerHPadding: Float = 8f,
    val repliesSpacing: Float = 5f,
    val indentCurve: Float = 12f,
    val indentColor: SchemeColor = Defaults.dividerColor,
    val cornerRadius: Float = 10f,
    val badge: BadgeTheme = BadgeTheme(),
    val bodyText: ThemeText = ThemeText(15f, Defaults.fontPrimary, ThemeFontWeight.Regular),
    val bodyAuthorSpacing: Float = 6f,
    val linespacing: Float = 0f,
    val bg: SchemeColor = Defaults.listSectionBG,
    val loadMoreInnerPadding: ThemePadding = ThemePadding(10f, 6f),
    val loadMoreText: ThemeText = ThemeText(15f, scheme("0B84FE"), ThemeFontWeight.Semibold),
    val loadMoreBackground: SchemeColor = Defaults.dividerColor,
    val unseenDot: SchemeColor = scheme("0B84FE"),
)

@Serializable
data class CommentsSectionTheme(
    val theme: CommentTheme = CommentTheme(),
    val spacing: Float = 12f,
    val divider: LineTheme = LineTheme(LineType.No, 1f, Defaults.dividerColor),
)

@Serializable
data class ListsTheme(
    val bg: ThemeBG = ThemeBG.Color(Defaults.defaultBG),
    val foreground: ThemeForegroundBG = ThemeForegroundBG(false, Defaults.listSectionBG),
    val dividersColors: SchemeColor = Defaults.dividerColor,
)

@Serializable
data class GeneralTheme(
    val navPanelBG: ThemeForegroundBG = ThemeForegroundBG(true, Defaults.clear),
    val tabBarBG: ThemeForegroundBG = ThemeForegroundBG(true, Defaults.clear),
    val floatingPanelsBG: ThemeForegroundBG = ThemeForegroundBG(true, Defaults.clear),
    val modalsBG: ThemeForegroundBG = ThemeForegroundBG(true, Defaults.clear),
    val accentColor: SchemeColor = scheme("0B84FE"),
)

@Serializable
data class WinstonThemeMeta(
    val name: String = "Untitled",
    val description: String = "",
    val color: ThemeColor = ThemeColor("0B84FE"),
    val icon: String = "paintbrush.fill",
    val author: String = "",
)

@Serializable
data class WinstonTheme(
    val metadata: WinstonThemeMeta = WinstonThemeMeta(),
    val id: String = UUID.randomUUID().toString(),
    val postLinks: SubPostsListTheme = SubPostsListTheme(),
    val posts: PostTheme = PostTheme(),
    val comments: CommentsSectionTheme = CommentsSectionTheme(),
    val lists: ListsTheme = ListsTheme(),
    val general: GeneralTheme = GeneralTheme(),
) {
    val isDefault: Boolean get() = id == DEFAULT_ID

    fun duplicate(): WinstonTheme = copy(
        id = UUID.randomUUID().toString(),
        metadata = if (metadata.name == "Default") metadata.copy(name = randomWord().replaceFirstChar { it.uppercase() }, author = "") else metadata,
    )

    companion object {
        const val DEFAULT_ID = "default"

        val Default = WinstonTheme(
            metadata = WinstonThemeMeta(
                name = "Default",
                description = "The default Winston theme. Follows the system style.",
                color = ThemeColor("0B84FE"),
                icon = "paintbrush.fill",
                author = "lo.cafe",
            ),
            id = DEFAULT_ID,
        )
    }
}

object Defaults {
    val fontPrimary = scheme("000000", "FFFFFF")
    val listSectionBG = scheme("FFFFFF", "1C1C1E")
    val defaultBG = scheme("F2F2F7", "000000")
    val dividerColor = scheme("C6C6C8", "3D3C41")
    val clear = scheme("FFFFFF", "FFFFFF", 0f)
}

/** Port of `randomWord()`: a pronounceable six-letter pseudo word. */
fun randomWord(length: Int = 6): String {
    val consonants = "bcdfghjklmnpqrstvwxyz"
    val vowels = "aeiou"
    return buildString {
        repeat(length) { i -> append(if (i % 2 == 0) consonants.random() else vowels.random()) }
    }
}

// region Swift-compatible serializers

private fun JsonObject.singleCase(): Pair<String, JsonElement?>? = entries.firstOrNull()?.let { it.key to it.value }

object FontWeightSerializer : KSerializer<ThemeFontWeight> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ThemeFontWeight")
    override fun serialize(encoder: Encoder, value: ThemeFontWeight) {
        val json = encoder as JsonEncoder
        json.encodeJsonElement(buildJsonObject { put(value.name.lowercase(), JsonObject(emptyMap())) })
    }

    override fun deserialize(decoder: Decoder): ThemeFontWeight {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        val name = when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> element.singleCase()?.first
            else -> null
        } ?: return ThemeFontWeight.Regular
        return ThemeFontWeight.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ThemeFontWeight.Regular
    }
}

object LineTypeSerializer : KSerializer<LineType> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("LineType")
    override fun serialize(encoder: Encoder, value: LineType) {
        (encoder as JsonEncoder).encodeJsonElement(buildJsonObject { put(value.name.lowercase(), JsonObject(emptyMap())) })
    }

    override fun deserialize(decoder: Decoder): LineType {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        val name = when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> element.singleCase()?.first
            else -> null
        } ?: return LineType.No
        return LineType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LineType.No
    }
}

object ThemeBGSerializer : KSerializer<ThemeBG> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ThemeBG")
    override fun serialize(encoder: Encoder, value: ThemeBG) {
        val json = encoder as JsonEncoder
        val element = when (value) {
            is ThemeBG.Color -> buildJsonObject {
                put("color", buildJsonObject { put("_0", json.json.encodeToJsonElement(ColorSchemes.serializer(ThemeColor.serializer()), value.color)) })
            }
            is ThemeBG.Img -> buildJsonObject {
                put("img", buildJsonObject { put("_0", json.json.encodeToJsonElement(ColorSchemes.serializer(String.serializer()), value.img)) })
            }
        }
        json.encodeJsonElement(element)
    }

    override fun deserialize(decoder: Decoder): ThemeBG {
        val json = decoder as JsonDecoder
        val obj = json.decodeJsonElement() as? JsonObject ?: return ThemeBG.Color(Defaults.defaultBG)
        val (case, payload) = obj.singleCase() ?: return ThemeBG.Color(Defaults.defaultBG)
        val inner = (payload as? JsonObject)?.get("_0") ?: payload
        return runCatching {
            when (case) {
                "img" -> ThemeBG.Img(json.json.decodeFromJsonElement(ColorSchemes.serializer(String.serializer()), inner!!))
                else -> ThemeBG.Color(json.json.decodeFromJsonElement(ColorSchemes.serializer(ThemeColor.serializer()), inner!!))
            }
        }.getOrDefault(ThemeBG.Color(Defaults.defaultBG))
    }
}

object UnseenTypeSerializer : KSerializer<UnseenType> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("UnseenType")
    override fun serialize(encoder: Encoder, value: UnseenType) {
        val json = encoder as JsonEncoder
        val element = when (value) {
            is UnseenType.Dot -> buildJsonObject {
                put("dot", buildJsonObject { put("_0", json.json.encodeToJsonElement(ColorSchemes.serializer(ThemeColor.serializer()), value.color)) })
            }
            UnseenType.Fade -> buildJsonObject { put("fade", JsonObject(emptyMap())) }
        }
        json.encodeJsonElement(element)
    }

    override fun deserialize(decoder: Decoder): UnseenType {
        val json = decoder as JsonDecoder
        val obj = json.decodeJsonElement() as? JsonObject ?: return UnseenType.Dot(scheme("4FFF85"))
        val (case, payload) = obj.singleCase() ?: return UnseenType.Dot(scheme("4FFF85"))
        if (case == "fade") return UnseenType.Fade
        val inner = (payload as? JsonObject)?.get("_0") ?: payload
        return runCatching { UnseenType.Dot(json.json.decodeFromJsonElement(ColorSchemes.serializer(ThemeColor.serializer()), inner!!)) }
            .getOrDefault(UnseenType.Dot(scheme("4FFF85")))
    }
}

// endregion
