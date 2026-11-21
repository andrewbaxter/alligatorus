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

public final class T0250DropScopeForkIdTest {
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

    private static SourceExpr dropScopeFork(TestMb mb) {
        return mb.call(
                mb.builtin("eval", "drop_scope"),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("xx", arg(mb, "xx")),
                        new TestMb.RecordPair("loc", arg(mb, "loc")),
                        new TestMb.RecordPair("fork", mb.bool(true)))));
    }

    private static SourceExpr probeValue(TestMb mb) {
        return mb.as(mb.as(mb.str("x"), mb.typesString()), mb.scopeUse("probe"));
    }

    @Test
    public void test00000SpeculativeDropForksGetOwnScopeIds() {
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
        var fork = mb.seqOf(mb.return_(sbNew(
                mb,
                mb.scopeUse("arg"),
                join(
                        mb,
                        strList(
                                mb,
                                mb.field(inner, mb.str("report")),
                                mb.str("fork"),
                                toStr(mb, mb.field(inner, mb.str("scope"))),
                                toStr(mb, mb.scopeUse("arg")))))));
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
                                                                new TestMb.RecordPair("fork", mb.stage(fork)),
                                                                new TestMb.RecordPair("merge", mb.stage(merge))))))))),
                mb.call(mb.field(mb.scopeUse("sd"), mb.str("finish")), mb.tupleOf()));
        var probeBind = mb.seqOf(
                mb.bind("__s1", mb.erValue(dropScopeFork(mb))),
                mb.bind("__s2", mb.erValue(dropScopeFork(mb))),
                mb.return_(eresultOk(
                        mb,
                        mb.typesBindResult(),
                        mb.call(
                                mb.evalBindResult(),
                                mb.recordOf(TList.of(
                                        new TestMb.RecordPair(
                                                "code",
                                                mb.erValue(
                                                        mb.pipe(
                                                                mb.field(arg(mb, "xx"), mb.str("target")),
                                                                mb.field(mb.evalTarget(), mb.str("seq")),
                                                                mb.recordOf(
                                                                        TList.of(
                                                                                new TestMb.RecordPair(
                                                                                        "loc", arg(mb, "loc")),
                                                                                new TestMb.RecordPair(
                                                                                        "entries",
                                                                                        mb.call(
                                                                                                mb.field(
                                                                                                        mb.call(
                                                                                                                mb
                                                                                                                        .typesList(),
                                                                                                                mb
                                                                                                                        .typesCode()),
                                                                                                        mb.str("new")),
                                                                                                mb.tupleOf(
                                                                                                        mb.field(
                                                                                                                arg(
                                                                                                                        mb,
                                                                                                                        "cv"),
                                                                                                                mb.str(
                                                                                                                        "code")),
                                                                                                        mb.scopeUse(
                                                                                                                "__s1"),
                                                                                                        mb.scopeUse(
                                                                                                                "__s2"))))))))),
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
                                TList.of(new TestMb.Branch(
                                        mb.operatorEq(
                                                mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(1.0), mb.typesLong())),
                                        mb.seqOf(mb.bind("p1", probeValue(mb))))),
                                Opt.none()),
                        mb.call(mb.log(), mb.str("after")))));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        assertEquals(5, messages.size(), () -> "logs=" + messages);
        var spec1 = messages.get(0).trim().split("\\s+");
        var spec2 = messages.get(1).trim().split("\\s+");
        var arm = messages.get(2).trim().split("\\s+");
        assertEquals("after", messages.get(3));
        var end = messages.get(4).trim().split("\\s+");
        assertEquals(16, end.length, () -> "final drop log: " + messages.get(4));
        assertEquals(
                "drop bind fork fork merge self other",
                String.join(" ", end[0], end[2], end[4], end[7], end[10], end[12], end[14]),
                () -> "final drop log: " + messages.get(4));
        var moduleScope = end[1];
        assertEquals(moduleScope, end[3], "the merged binding lands in the continuing (module) scope");
        assertEquals(moduleScope, end[5], "the if fork of `a` was forked from the module scope");
        assertEquals(moduleScope, end[11], "merge runs in the continuing (module) scope");
        var ifScope = end[6];
        assertEquals(ifScope, end[8], "the arm block fork of `a` was forked from the if scope");
        var armScope = end[9];
        assertEquals(armScope, end[13], "the merge's self is the arm block fork");
        var elseFork = end[15];
        assertEquals(4, arm.length, () -> "arm drop log: " + messages.get(2));
        assertEquals("drop bind", String.join(" ", arm[0], arm[2]), () -> "arm drop log: " + messages.get(2));
        assertEquals(armScope, arm[1], "the arm probe is dropped in the live arm scope");
        assertEquals(armScope, arm[3], "the arm probe was bound in the live arm scope");
        var speculative = new TList<String>();
        for (var spec : TList.of(spec1, spec2)) {
            var log = String.join(" ", spec);
            assertEquals(13, spec.length, () -> "speculative drop log: " + log);
            assertEquals(
                    "drop bind fork fork fork",
                    String.join(" ", spec[0], spec[2], spec[4], spec[7], spec[10]),
                    () -> "speculative drop log: " + log);
            assertEquals(moduleScope, spec[3], "the speculative fork descends from `a` bound in the module scope");
            assertEquals(moduleScope, spec[5]);
            assertEquals(ifScope, spec[6]);
            assertEquals(ifScope, spec[8]);
            assertEquals(armScope, spec[9], "the live binding carries the live arm scope's id");
            assertEquals(armScope, spec[11], "the speculative fork was forked from the live arm scope");
            assertEquals(spec[1], spec[12], "the speculative drop lands in the speculative fork's scope");
            speculative.add(spec[12]);
        }
        var first = speculative.get(0);
        var second = speculative.get(1);
        assertNotEquals(first, second, "each drop_scope(fork) gets its own scope id");
        for (var id : speculative) {
            assertNotEquals(moduleScope, id, "a speculative fork is not the module scope");
            assertNotEquals(ifScope, id, "a speculative fork is not the enclosing if scope");
            assertNotEquals(armScope, id, "a speculative fork is not the live arm scope");
            assertNotEquals(elseFork, id, "a speculative fork is not the else fork");
        }
        assertNotEquals(moduleScope, ifScope);
        assertNotEquals(moduleScope, armScope);
        assertNotEquals(moduleScope, elseFork);
        assertNotEquals(ifScope, armScope);
        assertNotEquals(ifScope, elseFork);
        assertNotEquals(armScope, elseFork);
    }
}
