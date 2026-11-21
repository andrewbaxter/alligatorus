package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0249BindingForkScopeIdTest {
    private static SourceExpr arg(TestMb mb, String key) {
        return mb.field(mb.scopeUse("arg"), mb.str(key));
    }

    private static SourceExpr scopeIdOf(TestMb mb, SourceExpr xx) {
        return mb.call(mb.builtin("eval", "scope_id"), xx);
    }

    private static SourceExpr toStr(TestMb mb, SourceExpr value) {
        return mb.call(mb.field(value, mb.str("to_string")), mb.tupleOf());
    }

    private static SourceExpr strList(TestMb mb, SourceExpr... parts) {
        return mb.call(mb.field(mb.call(mb.typesList(), mb.typesString()), mb.str("new")), mb.tupleOf(parts));
    }

    private static SourceExpr join(TestMb mb, SourceExpr list) {
        return mb.call(mb.field(list, mb.str("join")), mb.str(" "));
    }

    private static SourceExpr push(TestMb mb, SourceExpr list, SourceExpr value) {
        return mb.call(mb.field(list, mb.str("push")), value);
    }

    private static SourceExpr eresultOk(TestMb mb, SourceExpr type, SourceExpr value) {
        return mb.call(mb.field(mb.call(mb.typesEresult(), type), mb.str("ok")), value);
    }

    private static SourceExpr sbNew(TestMb mb, SourceExpr scope, SourceExpr report) {
        return mb.call(
                mb.lower(mb.field(mb.scopeUse("sb"), mb.str("new"))),
                mb.recordOf(TList.of(new TestMb.RecordPair("scope", scope), new TestMb.RecordPair("report", report))));
    }

    private static SourceExpr sbHere(TestMb mb) {
        var id = scopeIdOf(mb, arg(mb, "xx"));
        return sbNew(mb, id, join(mb, strList(mb, mb.str("bind"), toStr(mb, id))));
    }

    private static SourceExpr probeValue(TestMb mb) {
        return mb.as(mb.as(mb.str("x"), mb.typesString()), mb.scopeUse("probe"));
    }

    private static SourceExpr dynamicCondition(TestMb mb, boolean taken) {
        return mb.operatorEq(mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(taken ? 1.0 : 2.0), mb.typesLong()));
    }

    private static void check(int takenArm) {
        var mb = new TestMb();
        var otherScope = mb.call(
                mb.field(
                        mb.call(
                                mb.mustReinterpret(),
                                mb.tupleOf(mb.scopeUse("b"), mb.lower(mb.field(mb.scopeUse("sb"), mb.str("type"))))),
                        mb.str("get_scope")),
                mb.tupleOf());
        var inner = mb.scopeUse("inner");
        var merge = mb.seqOf(
                mb.bind(
                        "parts",
                        strList(
                                mb,
                                mb.str("merge"),
                                toStr(mb, scopeIdOf(mb, arg(mb, "xx"))),
                                mb.str("self"),
                                toStr(mb, mb.field(inner, mb.str("scope"))))),
                mb.foreach(
                        arg(mb, "others"),
                        mb.str("b"),
                        mb.seqOf(
                                mb.bind("other_scope", otherScope),
                                push(mb, mb.scopeUse("parts"), mb.str("other")),
                                push(mb, mb.scopeUse("parts"), toStr(mb, mb.scopeUse("other_scope"))))),
                mb.return_(eresultOk(
                        mb,
                        mb.evalBinding(),
                        sbNew(
                                mb,
                                scopeIdOf(mb, arg(mb, "xx")),
                                join(
                                        mb,
                                        strList(
                                                mb,
                                                mb.field(inner, mb.str("report")),
                                                join(mb, mb.scopeUse("parts"))))))));
        var drop = mb.seqOf(
                mb.bind(
                        "msg",
                        join(
                                mb,
                                strList(
                                        mb,
                                        mb.str("drop"),
                                        toStr(mb, mb.field(inner, mb.str("scope"))),
                                        mb.field(inner, mb.str("report"))))),
                mb.return_(mb.constEvalCode(mb.call(
                        mb.evalConstEval(),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("xx", arg(mb, "xx")),
                                new TestMb.RecordPair("loc", arg(mb, "loc")),
                                new TestMb.RecordPair(
                                        "staged", mb.stage(mb.call(mb.log(), mb.lower(mb.scopeUse("msg")))))))))));
        var scopeBinding = TList.<SourceExpr>of(
                mb.bind("sd", mb.call(mb.define(), mb.tupleOf())),
                mb.bind("sb", mb.call(mb.field(mb.scopeUse("sd"), mb.str("object")), mb.str("ScopeBinding"))),
                mb.call(
                        mb.field(mb.scopeUse("sb"), mb.str("impl")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair(
                                        "inner",
                                        mb.recordOf(TList.of(
                                                new TestMb.RecordPair("scope", mb.typesLong()),
                                                new TestMb.RecordPair("report", mb.typesString())))),
                                new TestMb.RecordPair("description", mb.optNoneString())))),
                mb.bind("gs", mb.call(mb.field(mb.scopeUse("sb"), mb.str("func")), mb.str("get_scope"))),
                mb.call(
                        mb.field(mb.scopeUse("gs"), mb.str("impl")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("arg", mb.tupleOf()),
                                new TestMb.RecordPair("ret", mb.optSomeType(mb.typesLong())),
                                new TestMb.RecordPair(
                                        "impl_body",
                                        mb.stage(mb.seqOf(mb.return_(mb.field(inner, mb.str("scope"))))))))),
                mb.call(
                        mb.field(mb.scopeUse("sb"), mb.str("impl_interface")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("iface_ref", mb.evalBinding()),
                                new TestMb.RecordPair(
                                        "record",
                                        mb.call(
                                                mb.field(
                                                        mb.call(
                                                                mb.typesMap(),
                                                                mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                        mb.str("new")),
                                                mb.recordOf(
                                                        TList.of(
                                                                new TestMb.RecordPair(
                                                                        "use",
                                                                        mb.stage(
                                                                                mb.panic(
                                                                                        mb.str(
                                                                                                "ScopeBinding.use unused")))),
                                                                new TestMb.RecordPair("drop", mb.stage(drop)),
                                                                new TestMb.RecordPair(
                                                                        "fork",
                                                                        mb.stage(
                                                                                mb.seqOf(
                                                                                        mb.return_(
                                                                                                sbNew(
                                                                                                        mb,
                                                                                                        mb.scopeUse(
                                                                                                                "arg"),
                                                                                                        mb.field(
                                                                                                                inner,
                                                                                                                mb.str(
                                                                                                                        "report"))))))),
                                                                new TestMb.RecordPair("merge", mb.stage(merge))))))))),
                mb.call(mb.field(mb.scopeUse("sd"), mb.str("finish")), mb.tupleOf()));
        var probeBind = mb.seqOf(mb.return_(eresultOk(
                mb,
                mb.typesBindResult(),
                mb.call(
                        mb.evalBindResult(),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("code", mb.field(arg(mb, "cv"), mb.str("code"))),
                                new TestMb.RecordPair("binding", sbHere(mb))))))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind(
                                "probe",
                                mb.lower(makeCanaryInstance(
                                        mb,
                                        "Probe",
                                        "dropped",
                                        mb.seqOf(mb.return_(sbHere(mb))),
                                        scopeBinding,
                                        Opt.some(probeBind)))),
                        mb.bind("a", probeValue(mb)),
                        mb.ifOf(
                                TList.of(
                                        new TestMb.Branch(
                                                dynamicCondition(mb, takenArm == 1),
                                                mb.seqOf(mb.bind("p1", probeValue(mb)))),
                                        new TestMb.Branch(
                                                dynamicCondition(mb, takenArm == 2),
                                                mb.seqOf(mb.bind("p2", probeValue(mb))))),
                                Opt.none()),
                        mb.call(mb.log(), mb.str("after")))));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        assertEquals(3, messages.size(), () -> "logs=" + messages);
        var arm = messages.get(0).trim().split("\\s+");
        assertEquals("after", messages.get(1));
        var end = messages.get(2).trim().split("\\s+");
        assertEquals("drop", arm[0], () -> "arm drop log: " + messages.get(0));
        assertEquals("bind", arm[2], () -> "arm drop log: " + messages.get(0));
        var armBind = arm[1];
        assertEquals(armBind, arm[3], "the arm probe is dropped in the scope it was bound in");
        assertEquals(12, end.length, () -> "final drop log: " + messages.get(2));
        assertEquals(
                "drop bind merge self other other",
                String.join(" ", end[0], end[2], end[4], end[6], end[8], end[10]),
                () -> "final drop log: " + messages.get(2));
        var moduleScope = end[3];
        assertEquals(moduleScope, end[5], "merge runs in the continuing (module) scope");
        assertEquals(moduleScope, end[1], "the merged binding lands in the continuing scope");
        var arm1 = end[7];
        var arm2 = end[9];
        var elseFork = end[11];
        assertEquals(takenArm == 1 ? arm1 : arm2, armBind, "the taken arm's fork id is the arm's own scope id");
        assertNotEquals(moduleScope, arm1);
        assertNotEquals(moduleScope, arm2);
        assertNotEquals(moduleScope, elseFork);
        assertNotEquals(arm1, arm2);
        assertNotEquals(arm1, elseFork);
        assertNotEquals(arm2, elseFork);
    }

    @Test
    public void test00000FirstArmForkIdIsItsScopeId() {
        check(1);
    }

    @Test
    public void test00010SecondArmForkIdIsItsScopeId() {
        check(2);
    }
}
