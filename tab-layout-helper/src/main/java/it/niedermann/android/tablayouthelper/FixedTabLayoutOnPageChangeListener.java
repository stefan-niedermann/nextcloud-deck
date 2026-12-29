package it.niedermann.android.tablayouthelper;

import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.tabs.TabLayout;

import java.lang.ref.WeakReference;

class FixedTabLayoutOnPageChangeListener extends ViewPager2.OnPageChangeCallback {
    private final WeakReference<TabLayout> mTabLayoutRef;
    private int mPreviousScrollState;
    private int mScrollState;

    FixedTabLayoutOnPageChangeListener(TabLayout tabLayout) {
        mTabLayoutRef = new WeakReference<>(tabLayout);
    }

    @Override
    public void onPageScrollStateChanged(int state) {
        mPreviousScrollState = mScrollState;
        mScrollState = state;
    }

    @Override
    public void onPageScrolled(int position, float positionOffset,
                               int positionOffsetPixels) {
        final TabLayout tabLayout = mTabLayoutRef.get();
        if (tabLayout != null && shouldUpdateScrollPosition()) {
            // Update the scroll position, only update the text selection if we're being
            // dragged (or we're settling after a drag)
            tabLayout.setScrollPosition(position, positionOffset, true);
        }
    }

    @Override
    public void onPageSelected(int position) {
        final TabLayout tabLayout = mTabLayoutRef.get();
        if (tabLayout != null && tabLayout.getSelectedTabPosition() != position) {
            // Select the tab, only updating the indicator if we're not being dragged/settled
            // (since onPageScrolled will handle that).
            tabLayout.selectTab(tabLayout.getTabAt(position),
                    mScrollState == ViewPager2.SCROLL_STATE_IDLE);
        }
    }

    private boolean shouldUpdateScrollPosition() {
        return (mScrollState == ViewPager2.SCROLL_STATE_DRAGGING) ||
                ((mScrollState == ViewPager2.SCROLL_STATE_SETTLING) && (mPreviousScrollState == ViewPager2.SCROLL_STATE_DRAGGING));
    }
}
