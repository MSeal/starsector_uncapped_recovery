package uncappedrecovery;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure pagination + selection bookkeeping for the bidirectional paged recovery
 * flow. Deliberately free of any game-API dependency (generic over {@code T}),
 * so it can be unit-tested in isolation — see {@code test/} / {@code ModTests}.
 *
 * <p>The normal and story-point lists are paged independently: page {@code k}
 * holds {@code normal[k*pageSize..]} and {@code story[k*pageSize..]}, and the
 * page count spans whichever list is longer. Selections accumulate in a single
 * set across all pages; re-confirming a page replaces only that page's
 * contribution, so the player can navigate in both directions without losing
 * picks made elsewhere.
 */
final class RecoveryPaging<T> {

    private final List<T> normal;
    private final List<T> story;
    private final int pageSize;
    private final int numPages;
    private final Set<T> selected = new LinkedHashSet<T>();
    private int currentPage;

    RecoveryPaging(List<T> normal, List<T> story, int pageSize) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize must be >= 1, was " + pageSize);
        }
        this.normal = copyOf(normal);
        this.story = copyOf(story);
        this.pageSize = pageSize;
        this.numPages = Math.max(1, Math.max(
                ceilDiv(this.normal.size(), pageSize),
                ceilDiv(this.story.size(), pageSize)));
        this.currentPage = 0;
    }

    int getPageSize() {
        return pageSize;
    }

    int getNumPages() {
        return numPages;
    }

    int getCurrentPage() {
        return currentPage;
    }

    boolean hasNextPage() {
        return currentPage < numPages - 1;
    }

    boolean hasPreviousPage() {
        return currentPage > 0;
    }

    void nextPage() {
        if (hasNextPage()) {
            currentPage++;
        }
    }

    void previousPage() {
        if (hasPreviousPage()) {
            currentPage--;
        }
    }

    /** Copy of the current page's slice of the normal recoverable list. */
    List<T> currentNormalPage() {
        return slice(normal, currentPage);
    }

    /** Copy of the current page's slice of the story-point recoverable list. */
    List<T> currentStoryPage() {
        return slice(story, currentPage);
    }

    int totalCount() {
        return normal.size() + story.size();
    }

    int selectedCount() {
        return selected.size();
    }

    /** All currently-selected ships, across every page, in selection order. */
    List<T> getSelectedList() {
        return new ArrayList<T>(selected);
    }

    /** Count of currently-selected ships drawn from the story-point list. */
    int selectedStoryCount() {
        int n = 0;
        for (T t : story) {
            if (selected.contains(t)) {
                n++;
            }
        }
        return n;
    }

    /** Selected normal-recovery ships, in the normal list's (priority) order. */
    List<T> getSelectedNormalList() {
        return selectedFrom(normal);
    }

    /** Selected story-point-recovery ships, in the story list's (priority) order. */
    List<T> getSelectedStoryList() {
        return selectedFrom(story);
    }

    private List<T> selectedFrom(List<T> source) {
        List<T> out = new ArrayList<T>();
        for (T t : source) {
            if (selected.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    /** The current page's ships that are currently selected, in page order. */
    List<T> selectedOnCurrentPageList() {
        List<T> out = new ArrayList<T>();
        for (T t : currentNormalPage()) {
            if (selected.contains(t)) {
                out.add(t);
            }
        }
        for (T t : currentStoryPage()) {
            if (selected.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    int selectedOnCurrentPage() {
        return selectedOnCurrentPageList().size();
    }

    /**
     * Records the player's pick for the current page: every ship on this page
     * is dropped from the running selection, then the picked ships that belong
     * to this page are re-added. Ships not on the current page are ignored, so
     * a stray entry can never be misattributed to this page.
     */
    void applyCurrentPageSelection(Collection<T> picked) {
        List<T> pageNormal = currentNormalPage();
        List<T> pageStory = currentStoryPage();
        selected.removeAll(pageNormal);
        selected.removeAll(pageStory);
        if (picked != null) {
            Set<T> onPage = new LinkedHashSet<T>(pageNormal);
            onPage.addAll(pageStory);
            for (T t : picked) {
                if (onPage.contains(t)) {
                    selected.add(t);
                }
            }
        }
    }

    private List<T> slice(List<T> full, int page) {
        int from = page * pageSize;
        if (from >= full.size()) {
            return new ArrayList<T>();
        }
        int to = Math.min(from + pageSize, full.size());
        return new ArrayList<T>(full.subList(from, to));
    }

    private static <T> List<T> copyOf(List<T> src) {
        return src == null ? new ArrayList<T>() : new ArrayList<T>(src);
    }

    /** {@code ceil(a / b)} for {@code b > 0}; 0 when {@code a <= 0}. */
    static int ceilDiv(int a, int b) {
        return a <= 0 ? 0 : (a + b - 1) / b;
    }

    /** Whether either list is too large for a single screen-safe picker page. */
    static boolean needsPaging(int normalSize, int storySize, int pageSize) {
        return normalSize > pageSize || storySize > pageSize;
    }
}
