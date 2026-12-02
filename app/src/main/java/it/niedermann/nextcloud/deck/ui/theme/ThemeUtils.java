package it.niedermann.nextcloud.deck.ui.theme;

import static com.nextcloud.android.common.ui.util.PlatformThemeUtil.isDarkMode;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.nextcloud.android.common.ui.color.ColorUtil;
import com.nextcloud.android.common.ui.theme.MaterialSchemes;
import com.nextcloud.android.common.ui.theme.ViewThemeUtilsBase;
import com.nextcloud.android.common.ui.theme.utils.AndroidViewThemeUtils;
import com.nextcloud.android.common.ui.theme.utils.AndroidXViewThemeUtils;
import com.nextcloud.android.common.ui.theme.utils.DialogViewThemeUtils;
import com.nextcloud.android.common.ui.theme.utils.MaterialViewThemeUtils;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import it.niedermann.nextcloud.deck.R;
import scheme.Scheme;

public class ThemeUtils extends ViewThemeUtilsBase {

    private static final ConcurrentMap<Integer, ThemeUtils> CACHE = new ConcurrentHashMap<>();

    public final AndroidViewThemeUtils platform;
    public final MaterialViewThemeUtils material;
    public final AndroidXViewThemeUtils androidx;
    public final DialogViewThemeUtils dialog;
    public final DeckViewThemeUtils deck;

    private ThemeUtils(
            final MaterialSchemes schemes,
            final ColorUtil colorUtil
    ) {
        super(schemes);

        this.platform = new AndroidViewThemeUtils(schemes, colorUtil);
        this.material = new MaterialViewThemeUtils(schemes, colorUtil);
        this.androidx = new AndroidXViewThemeUtils(schemes, this.platform);
        this.dialog = new DialogViewThemeUtils(schemes);
        this.deck = new DeckViewThemeUtils(schemes, this.material, this.platform);
    }

    /**
     * The app uses one accent colour on all screens. Colours of boards and accounts are arbitrary (often with a poor
     * contrast) and therefore only used as markers (e. g. a dot in front of a board), not to colour whole screens.
     *
     * @param color ignored, kept to avoid touching every caller
     */
    public static ThemeUtils of(@SuppressWarnings("unused") @ColorInt int color, @NonNull Context context) {
        final int accent = ContextCompat.getColor(context, R.color.defaultBrand);
        return CACHE.computeIfAbsent(accent, c -> new ThemeUtils(
                MaterialSchemes.Companion.fromColor(c),
                new ColorUtil(context)
        ));
    }

    public static ThemeUtils defaultBrand(@NonNull Context context) {
        return of(ContextCompat.getColor(context, R.color.defaultBrand), context);
    }

    @Deprecated
    public static Scheme createScheme(@SuppressWarnings("unused") @ColorInt int color, @NonNull Context context) {
        final int accent = ContextCompat.getColor(context, R.color.defaultBrand);
        return isDarkMode(context) ? Scheme.dark(accent) : Scheme.light(accent);
    }
}
