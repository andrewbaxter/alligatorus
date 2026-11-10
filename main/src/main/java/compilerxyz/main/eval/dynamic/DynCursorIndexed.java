package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.CodegenDescriptor;

public final class DynCursorIndexed {
    private final Object source;
    private int index;

    public DynCursorIndexed(Object source) {
        this.source = source;
        this.index = 0;
    }

    @CodegenDescriptor
    public Object source() {
        return source;
    }

    @CodegenDescriptor
    public boolean step(int size) {
        if (index >= size) return false;
        index++;
        return true;
    }

    @CodegenDescriptor
    public int position() {
        if (index == 0) throw new IllegalStateException("cursor get before step");
        return index - 1;
    }
}
