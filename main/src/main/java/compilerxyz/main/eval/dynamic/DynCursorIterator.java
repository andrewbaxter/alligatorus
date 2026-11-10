package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.Opt;
import java.util.Iterator;

public final class DynCursorIterator {
    private final Iterator<?> iterator;
    private Opt<Object> current;

    public DynCursorIterator(Iterator<?> iterator) {
        this.iterator = iterator;
        this.current = Opt.none();
    }

    @CodegenDescriptor
    public boolean step() {
        if (!iterator.hasNext()) return false;
        current = Opt.some(iterator.next());
        return true;
    }

    @CodegenDescriptor
    public Object current() {
        return current.optUnwrap();
    }
}
