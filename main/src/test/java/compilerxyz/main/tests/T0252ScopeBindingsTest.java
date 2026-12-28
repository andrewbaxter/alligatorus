package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0252ScopeBindingsTest {
    private static SourceExpr arg(TestMb mb, String key) {
        return mb.field(mb.scopeUse("arg"), mb.str(key));
    }

    private static SourceExpr toStr(TestMb mb, SourceExpr value) {
        return mb.call(mb.field(value, mb.str("to_string")), mb.tupleOf());
    }

    private static SourceExpr strList(TestMb mb, SourceExpr... parts) {
        return mb.call(mb.field(mb.call(mb.typesList(), mb.typesString()), mb.str("new")), mb.tupleOf(parts));
    }

    private static SourceExpr push(TestMb mb, SourceExpr list, SourceExpr value) {
        return mb.call(mb.field(list, mb.str("push")), value);
    }

    private static SourceExpr len(TestMb mb, SourceExpr list) {
        return mb.field(list, mb.str("len"));
    }

    private static SourceExpr asKey(TestMb mb, SourceExpr value) {
        return mb.as(value, mb.typesConstkey());
    }

    private static SourceExpr eresultOk(TestMb mb, SourceExpr type, SourceExpr value) {
        return mb.call(mb.field(mb.call(mb.typesEresult(), type), mb.str("ok")), value);
    }

    private static SourceExpr sbNew(TestMb mb, SourceExpr id) {
        return mb.call(
                mb.lower(mb.field(mb.scopeUse("sb"), mb.str("new"))),
                mb.recordOf(TList.of(new TestMb.RecordPair("id", id))));
    }

    private static SourceExpr sbFresh(TestMb mb) {
        return sbNew(mb, mb.call(mb.builtin("eval", "fresh_unique"), mb.tupleOf()));
    }

    private static SourceExpr probeValue(TestMb mb) {
        return mb.as(mb.as(mb.str("x"), mb.typesString()), mb.scopeUse("probe"));
    }

    private static SourceExpr dynamicCondition(TestMb mb, boolean taken) {
        return mb.operatorEq(mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(taken ? 1.0 : 2.0), mb.typesLong()));
    }

    private static int[] report(String tag, String message) {
        var parts = message.trim().split("\\s+");
        assertEquals(4, parts.length, () -> tag + " log: " + message);
        assertEquals(tag, parts[0], () -> tag + " log: " + message);
        return new int[] {Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])};
    }

    private static TList<String> withPrefix(TList<String> messages, String tag) {
        var out = new TList<String>();
        for (var m : messages) if (m.startsWith(tag + " ")) out.add(m);
        return out;
    }

    private static SourceExpr scan(TestMb mb, SourceExpr classify, String tag, SourceExpr last) {
        var report = mb.call(
                mb.field(
                        strList(
                                mb,
                                mb.str(tag),
                                toStr(mb, len(mb, mb.scopeUse("bs"))),
                                toStr(mb, len(mb, mb.scopeUse("sbs"))),
                                toStr(mb, len(mb, mb.scopeUse("selfs")))),
                        mb.str("join")),
                mb.str(" "));
        return mb.seqOf(
                mb.bind("bs", mb.call(mb.builtin("eval", "scope_bindings"), arg(mb, "xx"))),
                mb.bind("sbs", strList(mb)),
                mb.bind("selfs", strList(mb)),
                mb.foreach(mb.scopeUse("bs"), mb.str("b"), classify),
                mb.bind("msg", report),
                last);
    }

    private static void check(int takenArm) {
        var mb = new TestMb();
        var inner = mb.scopeUse("inner");
        var r = mb.scopeUse("r");
        var sameId = mb.operatorEq(
                asKey(mb, mb.call(mb.field(r, mb.str("get_id")), mb.tupleOf())),
                asKey(mb, mb.field(inner, mb.str("id"))));
        var classify = mb.matchEr(
                mb.call(
                        mb.reinterpret(),
                        mb.tupleOf(
                                arg(mb, "loc"),
                                mb.scopeUse("b"),
                                mb.lower(mb.field(mb.scopeUse("sb"), mb.str("type"))))),
                "r",
                mb.seqOf(
                        push(mb, mb.scopeUse("sbs"), mb.str("x")),
                        mb.ifOf(
                                TList.of(new TestMb.Branch(sameId, push(mb, mb.scopeUse("selfs"), mb.str("x")))),
                                Opt.none())),
                errs -> mb.seqOf());
        var logCode = mb.field(
                mb.erValue(mb.call(
                        mb.evalConstEval(),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("xx", arg(mb, "xx")),
                                new TestMb.RecordPair("loc", arg(mb, "loc")),
                                new TestMb.RecordPair(
                                        "staged", mb.stage(mb.call(mb.log(), mb.lower(mb.scopeUse("msg"))))))))),
                mb.str("code"));
        var use = scan(
                mb,
                classify,
                "use",
                mb.return_(mb.eresultCveOk(mb.call(mb.builtin("eval", "code_value_no_value"), logCode))));
        var drop = scan(
                mb,
                classify,
                "drop",
                mb.return_(mb.call(
                        mb.field(
                                mb.call(mb.typesEresult(), mb.call(mb.typesOption(), mb.typesCodeValue())),
                                mb.str("ok")),
                        mb.call(
                                mb.field(mb.call(mb.typesOption(), mb.typesCodeValue()), mb.str("some")),
                                mb.call(mb.builtin("eval", "code_value_no_value"), logCode)))));
        var fork = mb.seqOf(mb.return_(sbNew(mb, mb.field(inner, mb.str("id")))));
        var merge = mb.seqOf(mb.return_(eresultOk(mb, mb.evalBinding(), sbNew(mb, mb.field(inner, mb.str("id"))))));
        var scopeBinding = TList.<SourceExpr>of(
                mb.bind("sd", mb.call(mb.define(), mb.tupleOf())),
                mb.bind("sb", mb.call(mb.field(mb.scopeUse("sd"), mb.str("object")), mb.str("ScopeBinding"))),
                mb.call(
                        mb.field(mb.scopeUse("sb"), mb.str("impl")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair(
                                        "inner",
                                        mb.recordOf(
                                                TList.of(new TestMb.RecordPair("id", mb.builtin("types", "unique"))))),
                                new TestMb.RecordPair("description", mb.optNoneString())))),
                mb.bind("gi", mb.call(mb.field(mb.scopeUse("sb"), mb.str("func")), mb.str("get_id"))),
                mb.call(
                        mb.field(mb.scopeUse("gi"), mb.str("impl")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("arg", mb.tupleOf()),
                                new TestMb.RecordPair("ret", mb.optSomeType(mb.builtin("types", "unique"))),
                                new TestMb.RecordPair(
                                        "impl_body", mb.stage(mb.seqOf(mb.return_(mb.field(inner, mb.str("id")))))),
                                new TestMb.RecordPair("exception_type", mb.optNoneType())))),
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
                                                mb.recordOf(TList.of(
                                                        new TestMb.RecordPair("use", mb.stage(use)),
                                                        new TestMb.RecordPair("drop", mb.stage(drop)),
                                                        new TestMb.RecordPair("fork", mb.stage(fork)),
                                                        new TestMb.RecordPair("merge", mb.stage(merge))))))))),
                mb.call(mb.field(mb.scopeUse("sd"), mb.str("finish")), mb.tupleOf()));
        var probeBind = mb.seqOf(mb.return_(eresultOk(
                mb,
                mb.typesBindResult(),
                mb.call(
                        mb.evalBindResult(),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("code", mb.field(arg(mb, "cv"), mb.str("code"))),
                                new TestMb.RecordPair("binding", sbFresh(mb))))))));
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
                                        mb.seqOf(mb.return_(sbFresh(mb))),
                                        scopeBinding,
                                        Opt.some(probeBind)))),
                        mb.bind("a", probeValue(mb)),
                        mb.scopeUse("a"),
                        mb.seqOf(
                                mb.bind("b", probeValue(mb)),
                                mb.scopeUse("b"),
                                mb.seqOf(mb.bind("c", probeValue(mb)), mb.scopeUse("c")),
                                mb.scopeUse("b")),
                        mb.ifOf(
                                TList.of(
                                        new TestMb.Branch(
                                                dynamicCondition(mb, takenArm == 1),
                                                mb.seqOf(mb.bind("p1", probeValue(mb)), mb.scopeUse("p1"))),
                                        new TestMb.Branch(
                                                dynamicCondition(mb, takenArm == 2),
                                                mb.seqOf(
                                                        mb.bind("p2", probeValue(mb)),
                                                        mb.bind("q2", probeValue(mb)),
                                                        mb.scopeUse("q2")))),
                                Opt.none()),
                        mb.scopeUse("a"),
                        mb.call(mb.log(), mb.str("after")))));
        var all = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        var messages = withPrefix(all, "use");
        var drops = withPrefix(all, "drop");
        assertEquals(messages.size() + drops.size() + 1, all.size(), () -> "logs=" + all);
        assertEquals(true, all.contains("after"), () -> "logs=" + all);
        assertEquals(6, messages.size(), () -> "logs=" + all);
        var top = report("use", messages.get(0));
        int base = top[0] - top[1];
        var expectedProbes = new int[] {1, 2, 3, 2, takenArm == 1 ? 2 : 3, 1};
        for (int i = 0; i < expectedProbes.length; i++) {
            var counts = report("use", messages.get(i));
            int at = i;
            assertEquals(expectedProbes[i], counts[1], () -> "live probes at use " + at + ": " + all);
            assertEquals(base + expectedProbes[i], counts[0], () -> "scope bindings at use " + at + ": " + all);
            assertEquals(1, counts[2], () -> "own binding listed once at use " + at + ": " + all);
        }
        assertEquals(takenArm == 1 ? 4 : 5, drops.size(), () -> "logs=" + all);
        for (int i = 0; i < drops.size(); i++) {
            var counts = report("drop", drops.get(i));
            int at = i;
            assertEquals(base, counts[0] - counts[1], () -> "non-probe bindings at drop " + at + ": " + all);
            assertEquals(0, counts[2], () -> "dropped binding listed in its own drop " + at + ": " + all);
        }
    }

    @Test
    public void test00000FirstArmBindingsOnly() {
        check(1);
    }

    @Test
    public void test00010SecondArmBindingsOnly() {
        check(2);
    }
}
