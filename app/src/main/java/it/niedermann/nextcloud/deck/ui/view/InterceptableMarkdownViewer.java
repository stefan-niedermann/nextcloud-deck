package it.niedermann.nextcloud.deck.ui.view;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import it.niedermann.android.markdown.MarkdownViewerImpl;

public class InterceptableMarkdownViewer extends MarkdownViewerImpl {

    @Nullable
    private OnImageInterceptedListener onImageInterceptedListener;

    public InterceptableMarkdownViewer(@NonNull Context context) {
        super(context);
    }

    public InterceptableMarkdownViewer(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public InterceptableMarkdownViewer(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setOnImageInterceptedListener(@Nullable OnImageInterceptedListener onImageInterceptedListener) {
        this.onImageInterceptedListener = onImageInterceptedListener;
    }

    @Override
    public boolean shouldRenderImage(@NonNull String url) {
        return onImageInterceptedListener != null
                ? onImageInterceptedListener.onImageIntercepted(url)
                : super.shouldRenderImage(url);
    }

    @FunctionalInterface
    public interface OnImageInterceptedListener {
        boolean onImageIntercepted(@NonNull String url);
    }
}
