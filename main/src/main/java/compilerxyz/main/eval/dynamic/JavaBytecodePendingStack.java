package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.BindingId;
import compilerxyz.prelude.util.TList;
import java.util.IdentityHashMap;

public final class JavaBytecodePendingStack {
    private final TList<JavaBytecodeReg> regs = new TList<>();
    private final TList<Integer> below = new TList<>();
    private final IdentityHashMap<BindingId, Integer> at = new IdentityHashMap<>();

    public boolean pendingIsEmpty() {
        return at.isEmpty();
    }

    public int pendingSize() {
        return at.size();
    }

    public void pendingPush(JavaBytecodeReg reg) {
        at.put(reg.key, regs.size());
        below.add(regs.size());
        regs.add(reg);
    }

    public int pendingLiveBelow(int index) {
        int found = index;
        while (found >= 0 && below.get(found) != found) {
            found = below.get(found);
        }
        int walk = index;
        while (walk >= 0 && below.get(walk) != walk) {
            int next = below.get(walk);
            below.set(walk, found);
            walk = next;
        }
        return found;
    }

    public BindingId pendingKeyAt(int index) {
        return regs.get(index).key;
    }

    public int pendingTop() {
        return regs.size() - 1;
    }

    public int pendingLinkDepth(int index) {
        int depth = 0;
        for (int cursor = index; cursor >= 0 && below.get(cursor) != cursor; cursor = below.get(cursor)) depth++;
        return depth;
    }

    public void pendingRemove(BindingId key) {
        var index = at.remove(key);
        if (index == null) throw new AssertionError("stack register is not pending");
        below.set(index, index - 1);
        while (!regs.isEmpty() && below.get(regs.size() - 1) != regs.size() - 1) {
            regs.removeLast();
            below.removeLast();
        }
    }

    public void pendingPopTop() {
        at.remove(regs.removeLast().key);
        below.removeLast();
        while (!regs.isEmpty() && below.get(regs.size() - 1) != regs.size() - 1) {
            regs.removeLast();
            below.removeLast();
        }
    }
}
