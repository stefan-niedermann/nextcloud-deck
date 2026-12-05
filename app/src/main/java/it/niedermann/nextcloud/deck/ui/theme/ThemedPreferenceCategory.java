package it.niedermann.nextcloud.deck.ui.theme;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.TextViewCompat;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceViewHolder;

import it.niedermann.nextcloud.deck.R;

public class ThemedPreferenceCategory extends PreferenceCategory {

    /**
     * Section headers in small spaced capitals, as in the Compose screens.
     */
    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final var view = holder.itemView.findViewById(android.R.id.title);
        if (view instanceof TextView title) {
            TextViewCompat.setTextAppearance(title, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            title.setAllCaps(true);
            title.setLetterSpacing(0.08f);
            title.setTypeface(ResourcesCompat.getFont(getContext(), R.font.jakarta_family));
            final var typedValue = new TypedValue();
            if (getContext().getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, typedValue, true)) {
                title.setTextColor(typedValue.data);
            }
        }
    }

    public ThemedPreferenceCategory(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public ThemedPreferenceCategory(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public ThemedPreferenceCategory(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public ThemedPreferenceCategory(Context context) {
        super(context);
    }
}
