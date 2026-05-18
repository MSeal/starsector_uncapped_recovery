package uncappedrecovery;

import org.json.JSONObject;

import com.fs.starfarer.api.Global;

/**
 * Loads the mod's configuration from {@code data/config/uncapped_recovery.json}.
 *
 * <p>The mod reads its <em>own</em> JSON file via the sanctioned
 * {@code Global.getSettings().loadJSON} API (the file I/O happens game-side, so
 * it is not blocked by the mod sandbox) rather than adding keys to the shared
 * {@code settings.json} — mod-added keys there are not reliably visible to
 * {@code getInt}/{@code getBoolean}.
 *
 * <p>{@link #load()} logs what it read (or that it failed), so a configuration
 * problem is diagnosable straight from {@code starsector.log}.
 */
final class Config {

    private static final String PATH = "data/config/uncapped_recovery.json";
    private static final String MOD_ID = "uncapped_recovery";
    private static final int DEFAULT_MAX = 999999;

    private static boolean loaded = false;
    private static int maxRecoverablePerType = DEFAULT_MAX;
    private static boolean debugSelector = false;
    private static boolean nativeIcons = true;
    private static boolean cellDesignType = true;
    private static boolean showOwnCaptains = true;

    private Config() {
    }

    /** (Re)reads the config file. Safe to call repeatedly; logs the outcome. */
    static synchronized void load() {
        loaded = true;
        try {
            JSONObject json = Global.getSettings().loadJSON(PATH, MOD_ID);
            int max = json.optInt("maxRecoverablePerType", DEFAULT_MAX);
            maxRecoverablePerType = max > 0 ? max : DEFAULT_MAX;
            debugSelector = json.optBoolean("debugSelector", false);
            nativeIcons = json.optBoolean("nativeIcons", true);
            cellDesignType = json.optBoolean("cellDesignType", true);
            showOwnCaptains = json.optBoolean("showOwnCaptains", true);
            Log.info("config loaded from " + PATH + ": maxRecoverablePerType="
                    + maxRecoverablePerType + ", debugSelector=" + debugSelector
                    + ", nativeIcons=" + nativeIcons
                    + ", cellDesignType=" + cellDesignType
                    + ", showOwnCaptains=" + showOwnCaptains);
        } catch (Throwable t) {
            maxRecoverablePerType = DEFAULT_MAX;
            debugSelector = false;
            nativeIcons = true;
            cellDesignType = true;
            showOwnCaptains = true;
            Log.warn("could not load " + PATH + " - using defaults "
                    + "(maxRecoverablePerType=" + DEFAULT_MAX + ", debugSelector=false"
                    + ", nativeIcons=true, cellDesignType=true, showOwnCaptains=true)", t);
        }
    }

    static int getMaxRecoverablePerType() {
        if (!loaded) {
            load();
        }
        return maxRecoverablePerType;
    }

    static boolean isDebugSelectorEnabled() {
        if (!loaded) {
            load();
        }
        return debugSelector;
    }

    /**
     * When true the selector renders ship icons with the game's native
     * {@code addShipList} widget ({@code RecoveryShipSelectorNative}); when
     * false it uses the hand-drawn fallback ({@code RecoveryShipSelector}).
     */
    static boolean isNativeIcons() {
        if (!loaded) {
            load();
        }
        return nativeIcons;
    }

    /**
     * When true each recovery cell shows the hull's design-type caption along
     * the bottom of its icon; set false to hide that overlay text.
     */
    static boolean isCellDesignType() {
        if (!loaded) {
            load();
        }
        return cellDesignType;
    }

    /**
     * When true a recovery cell for one of the player's own ships shows that
     * ship's captain on the icon; when false no captain is shown. Enemy ships
     * never show a captain regardless of this setting.
     */
    static boolean isShowOwnCaptains() {
        if (!loaded) {
            load();
        }
        return showOwnCaptains;
    }
}
