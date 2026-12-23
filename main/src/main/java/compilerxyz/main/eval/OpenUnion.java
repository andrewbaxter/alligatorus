package compilerxyz.main.eval;

public interface OpenUnion<G> {
    Unique openUnionTag();

    G openUnionData();

    static <G, T extends G> EResult<T> openUnionCast(
            QExprId loc, OpenUnion<G> union, OpenUnionMember<G, T> member, String what) {
        if (!union.openUnionTag().equals(member.tag())) {
            return EResult.err(loc, what + " is not " + member.desc());
        }
        return EResult.ok(member.cls().cast(union.openUnionData()));
    }
}
