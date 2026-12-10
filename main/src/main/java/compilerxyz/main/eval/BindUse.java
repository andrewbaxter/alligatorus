package compilerxyz.main.eval;

public record BindUse(boolean evaluated, boolean read, boolean dropped) {
    public static final BindUse NONE = new BindUse(false, false, false);
    public static final BindUse EVALUATED = new BindUse(true, false, false);
    public static final BindUse READ = new BindUse(false, true, false);
    public static final BindUse DROPPED = new BindUse(false, false, true);

    public BindUse bindUseMerge(BindUse other) {
        return new BindUse(evaluated || other.evaluated, read || other.read, dropped || other.dropped);
    }
}
