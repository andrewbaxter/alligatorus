package compilerxyz.main.eval;

public record OpenUnionMember<G, T extends G>(Unique tag, String desc, Class<T> cls) {}
