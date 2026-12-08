package it.niedermann.nextcloud.deck.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.FrameLayout;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.nextcloud.android.common.ui.theme.utils.ColorRole;

import it.niedermann.nextcloud.deck.databinding.ViewExternalImagesAlertBinding;
import it.niedermann.nextcloud.deck.ui.theme.ThemeUtils;
import it.niedermann.nextcloud.deck.ui.theme.Themed;

public class ExternalImagesAlertView extends FrameLayout implements Themed {

    private final ViewExternalImagesAlertBinding binding;

    public ExternalImagesAlertView(@NonNull Context context) {
        this(context, null);
    }

    public ExternalImagesAlertView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ExternalImagesAlertView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        binding = ViewExternalImagesAlertBinding.inflate(LayoutInflater.from(context), this, true);
    }

    public void setOnShowOnceListener(@Nullable Runnable listener) {
        binding.externalImagesAlertButtonShow.setOnClickListener(v -> {
            if (listener != null) {
                listener.run();
            }
        });
    }

    public void setOnShowAlwaysListener(@Nullable Runnable listener) {
        binding.externalImagesAlertButtonAlways.setOnClickListener(v -> {
            if (listener != null) {
                listener.run();
            }
        });
    }

    @Override
    public void applyTheme(@ColorInt int color) {
        applyTheme(ThemeUtils.of(color, getContext()));
    }

    public void applyTheme(@NonNull ThemeUtils utils) {
        utils.platform.colorViewBackground(binding.getRoot(), ColorRole.SURFACE_VARIANT);
        utils.material.colorMaterialButtonPrimaryFilled(binding.externalImagesAlertButtonShow);
        utils.material.colorMaterialButtonPrimaryOutlined(binding.externalImagesAlertButtonAlways);
        utils.platform.colorImageView(binding.externalImagesAlertIcon, ColorRole.PRIMARY);
    }
}
