package compilerxyz.main.eval.value.source_object;

public interface SourceObjectConstructor {
    Object sourceObjectConstructorNew(Object underlying);

    Object sourceObjectConstructorEmpty();
}
