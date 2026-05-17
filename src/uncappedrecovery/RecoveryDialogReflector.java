package uncappedrecovery;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fs.starfarer.api.fleet.FleetMemberAPI;

/**
 * Best-effort reflection bridge to the game's obfuscated post-combat recovery
 * dialog, {@code com.fs.starfarer.ui.newui.FleetMemberRecoveryDialog}.
 *
 * <p>That dialog exposes no API for pre-selecting ships, so the paged recovery
 * UI restores a page's earlier picks by locating the live dialog instance and
 * replaying clicks through its public — and, fortunately, un-obfuscated —
 * {@code fleetMemberClicked} method.
 *
 * <p><b>Everything here is guarded.</b> Any failure (most likely a future
 * Starsector update renaming internals) is swallowed; the only consequence is
 * that a page's earlier selections are not visually restored. Paged recovery
 * itself keeps working. See {@code notes/approach.md}.
 */
final class RecoveryDialogReflector {

    private static final String RECOVERY_DIALOG_CLASS =
            "com.fs.starfarer.ui.newui.FleetMemberRecoveryDialog";
    private static final String STARFARER_PREFIX = "com.fs.starfarer";

    /** Object-graph scan bounds — generous, but keeps a stray scan finite. */
    private static final int MAX_DEPTH = 10;
    private static final int NODE_BUDGET = 20000;

    private RecoveryDialogReflector() {
    }

    /**
     * Searches the object graph reachable from {@code interactionDialog} for the
     * live {@link #RECOVERY_DIALOG_CLASS} instance shown by
     * {@code showFleetMemberRecoveryDialog}. Returns {@code null} if not found.
     */
    static Object findRecoveryDialog(Object interactionDialog) {
        if (interactionDialog == null) {
            return null;
        }
        try {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
            Deque<Object[]> stack = new ArrayDeque<Object[]>();
            stack.push(new Object[] { interactionDialog, Integer.valueOf(0) });
            int budget = NODE_BUDGET;
            while (!stack.isEmpty() && budget-- > 0) {
                Object[] frame = stack.pop();
                Object obj = frame[0];
                int depth = ((Integer) frame[1]).intValue();
                if (obj == null || visited.contains(obj)) {
                    continue;
                }
                visited.add(obj);
                if (RECOVERY_DIALOG_CLASS.equals(obj.getClass().getName())) {
                    return obj;
                }
                if (depth < MAX_DEPTH) {
                    expand(obj, depth, stack);
                }
            }
        } catch (Throwable t) {
            Log.warn("error while scanning for the recovery dialog", t);
        }
        return null;
    }

    /**
     * Replays selection of {@code ships} on an open recovery dialog by invoking
     * its {@code fleetMemberClicked} for each. Best-effort; any ship whose icon
     * cannot be resolved is skipped. Intended for a freshly-opened (all-unselected)
     * picker, so it does not check existing state.
     */
    static void selectShips(Object recoveryDialog, List<FleetMemberAPI> ships) {
        if (recoveryDialog == null || ships == null || ships.isEmpty()) {
            return;
        }
        try {
            Method clicked = findMethod(recoveryDialog.getClass(), "fleetMemberClicked", 3);
            if (clicked == null) {
                Log.warn("recovery dialog has no fleetMemberClicked method - "
                        + "prior selection not restored");
                return;
            }
            clicked.setAccessible(true);
            List<Object> panels = findIconPanels(recoveryDialog);
            if (panels.isEmpty()) {
                Log.warn("recovery dialog ship-list panels not found - "
                        + "prior selection not restored");
                return;
            }
            int restored = 0;
            int missed = 0;
            for (FleetMemberAPI ship : ships) {
                Object icon = resolveIcon(panels, ship);
                if (icon == null) {
                    missed++;
                    continue;
                }
                try {
                    // Third arg null: the game treats it as "no UI slot", which
                    // skips the over-max / story-point warning popups - correct
                    // for restoring an already-valid prior selection.
                    clicked.invoke(recoveryDialog, ship, icon, null);
                    restored++;
                } catch (Throwable t) {
                    missed++;
                    Log.warn("failed to re-select a ship while restoring a page", t);
                }
            }
            Log.info("restored " + restored + " of " + ships.size() + " prior selection(s)"
                    + (missed > 0 ? " (" + missed + " could not be restored)" : ""));
        } catch (Throwable t) {
            Log.warn("error restoring a page's prior selection", t);
        }
    }

    /**
     * Disables the recovery dialog's own per-confirm story-point spend.
     *
     * <p>The dialog spends story points on its Recover button, gated on a single
     * {@code boolean} field (set true when a non-empty story list was passed).
     * Flipping that field to {@code false} skips the spend; the "Difficult
     * recovery" section stays visible because its layout already ran in the
     * constructor. The mod then spends story points itself, once, at Finish.
     *
     * <p>{@code FleetMemberRecoveryDialog} declares exactly one boolean field,
     * so this is unambiguous. Best-effort: a failure is logged, and the picker
     * would simply spend per-page as in vanilla.
     */
    static void suppressStoryPointSpend(Object recoveryDialog) {
        if (recoveryDialog == null) {
            return;
        }
        try {
            for (Class<?> c = recoveryDialog.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() == boolean.class && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        f.setBoolean(recoveryDialog, false);
                        Log.info("per-page story-point spend suppressed");
                        return;
                    }
                }
            }
            Log.warn("recovery dialog: no boolean field found - per-page story-point "
                    + "spend NOT suppressed (story points may be spent early)");
        } catch (Throwable t) {
            Log.warn("failed to suppress per-page story-point spend", t);
        }
    }

    // --- internals ----------------------------------------------------------

    /** Pushes the traversable children of {@code obj} onto the scan stack. */
    private static void expand(Object obj, int depth, Deque<Object[]> stack) {
        if (obj instanceof Collection) {
            for (Object e : (Collection<?>) obj) {
                push(stack, e, depth);
            }
            return;
        }
        if (obj instanceof Map) {
            for (Object e : ((Map<?, ?>) obj).values()) {
                push(stack, e, depth);
            }
            return;
        }
        Class<?> cls = obj.getClass();
        if (cls.isArray()) {
            if (!cls.getComponentType().isPrimitive()) {
                int len = Array.getLength(obj);
                for (int i = 0; i < len; i++) {
                    push(stack, Array.get(obj, i), depth);
                }
            }
            return;
        }
        if (!cls.getName().startsWith(STARFARER_PREFIX)) {
            return;
        }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    push(stack, f.get(obj), depth);
                } catch (Throwable t) {
                    // skip field
                }
            }
        }
    }

    private static void push(Deque<Object[]> stack, Object child, int depth) {
        if (child == null) {
            return;
        }
        Class<?> cc = child.getClass();
        boolean traversable = cc.getName().startsWith(STARFARER_PREFIX)
                || child instanceof Collection
                || child instanceof Map
                || (cc.isArray() && !cc.getComponentType().isPrimitive());
        if (traversable) {
            stack.push(new Object[] { child, Integer.valueOf(depth + 1) });
        }
    }

    /** Recovery-dialog fields whose value exposes {@code getIconForMember} — the ship-list panels. */
    private static List<Object> findIconPanels(Object recoveryDialog) {
        List<Object> panels = new ArrayList<Object>();
        for (Class<?> c = recoveryDialog.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object val = f.get(recoveryDialog);
                    if (val != null
                            && findMethod(val.getClass(), "getIconForMember", 1) != null
                            && !containsIdentity(panels, val)) {
                        panels.add(val);
                    }
                } catch (Throwable t) {
                    // skip field
                }
            }
        }
        return panels;
    }

    private static Object resolveIcon(List<Object> panels, FleetMemberAPI ship) {
        for (Object panel : panels) {
            try {
                Method m = findMethod(panel.getClass(), "getIconForMember", 1);
                if (m == null) {
                    continue;
                }
                m.setAccessible(true);
                Object icon = m.invoke(panel, ship);
                if (icon != null) {
                    return icon;
                }
            } catch (Throwable t) {
                // try next panel
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> cls, String name, int paramCount) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.isSynthetic()
                        && m.getName().equals(name)
                        && m.getParameterTypes().length == paramCount) {
                    return m;
                }
            }
        }
        return null;
    }

    private static boolean containsIdentity(List<Object> list, Object value) {
        for (Object o : list) {
            if (o == value) {
                return true;
            }
        }
        return false;
    }
}
