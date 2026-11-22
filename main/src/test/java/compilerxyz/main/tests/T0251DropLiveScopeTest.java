package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindingDynamic;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryConstructor;
import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0251DropLiveScopeTest {
    private static SourceExpr arg(TestMb mb, String key) {
        return mb.field(mb.scopeUse("arg"), mb.str(key));
    }

    private static SourceExpr inner(TestMb mb, String key) {
        return mb.field(mb.scopeUse("inner"), mb.str(key));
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

    private static SourceExpr strListType(TestMb mb) {
        return mb.call(mb.typesList(), mb.typesString());
    }

    private static SourceExpr eresultOk(TestMb mb, SourceExpr type, SourceExpr value) {
        return mb.call(mb.field(mb.call(mb.typesEresult(), type), mb.str("ok")), value);
    }

    private static SourceExpr typesBindingSetter(TestMb mb) {
        return mb.builtin("eval", "binding_setter");
    }

    private static SourceExpr optSetterType(TestMb mb) {
        return mb.call(mb.typesOption(), typesBindingSetter(mb));
    }

    private static SourceExpr setterGet(TestMb mb, SourceExpr setter) {
        return mb.pipe(
                setter,
                mb.field(typesBindingSetter(mb), mb.str("get")),
                (mb.recordOf(TList.of(
                        new TestMb.RecordPair("xx", arg(mb, "xx")), new TestMb.RecordPair("loc", arg(mb, "loc"))))));
    }

    private static SourceExpr matchOpt(TestMb mb, SourceExpr base, String key, SourceExpr some, SourceExpr none) {
        return mb.matchOf(
                base,
                mb.str(key),
                TList.of(new TestMb.Branch(mb.str("some"), some), new TestMb.Branch(mb.str("none"), none)),
                Opt.none());
    }

    private static SourceExpr rbNew(TestMb mb, SourceExpr report, SourceExpr uses, SourceExpr selfSetter) {
        return mb.call(
                mb.lower(mb.field(mb.scopeUse("rb"), mb.str("new"))),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("report", report),
                        new TestMb.RecordPair("uses", uses),
                        new TestMb.RecordPair("self_setter", selfSetter))));
    }

    private static SourceExpr logStaged(TestMb mb, String msgName) {
        return mb.constEvalCode(mb.call(
                mb.evalConstEval(),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("xx", arg(mb, "xx")),
                        new TestMb.RecordPair("loc", arg(mb, "loc")),
                        new TestMb.RecordPair(
                                "staged", mb.stage(mb.call(mb.log(), mb.lower(mb.scopeUse(msgName)))))))));
    }

    private static SourceExpr rootFunc(TestMb mb, String name, SourceExpr ret, String field) {
        return mb.seqOf(
                mb.bind("f_" + name, mb.call(mb.field(mb.scopeUse("rb"), mb.str("func")), mb.str(name))),
                mb.call(
                        mb.field(mb.scopeUse("f_" + name), mb.str("impl")),
                        mb.recordOf(TList.of(
                                new TestMb.RecordPair("arg", mb.tupleOf()),
                                new TestMb.RecordPair("ret", mb.optSomeType(ret)),
                                new TestMb.RecordPair(
                                        "impl_body", mb.stage(mb.seqOf(mb.return_(inner(mb, field)))))))));
    }

    @Test
    public void test00000DropsResolveLiveBindingsNotThemselves() {
        var mb = new TestMb();
        SourceExpr holdDrop;
        {
            var resolved = mb.seqOf(
                    mb.bind(
                            "root",
                            (mb.call(
                                    mb.mustReinterpret(),
                                    mb.tupleOf(
                                            mb.scopeUse("b"), mb.lower(mb.field(mb.scopeUse("rb"), mb.str("type"))))))),
                    push(
                            mb,
                            (mb.call(mb.field(mb.scopeUse("root"), mb.str("get_report")), mb.tupleOf())),
                            inner(mb, "tag")),
                    push(mb, mb.scopeUse("parts"), mb.str("resolved")));
            var unresolved = push(mb, mb.scopeUse("parts"), mb.str("unresolved"));
            holdDrop = mb.seqOf(
                    mb.bind("parts", strList(mb, mb.str("hold"), inner(mb, "tag"))),
                    matchOpt(mb, setterGet(mb, inner(mb, "setter")), "b", resolved, unresolved),
                    mb.bind("msg", join(mb, mb.scopeUse("parts"))),
                    mb.return_(logStaged(mb, "msg")));
        }
        SourceExpr holdBind;
        {
            var defaultBind = mb.pipe(
                    mb.field(
                            mb.call(
                                    mb.evalAspectLookup(),
                                    mb.tupleOf(mb.typesString(), mb.evalAspectBind(), arg(mb, "xx"))),
                            mb.str("value")),
                    mb.field(mb.evalAspectBind(), mb.str("bind")),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("xx", arg(mb, "xx")),
                            new TestMb.RecordPair("loc", arg(mb, "loc")),
                            new TestMb.RecordPair("cv", arg(mb, "cv")))));
            var speculative = mb.call(
                    mb.builtin("eval", "drop_scope"),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("xx", arg(mb, "xx")),
                            new TestMb.RecordPair("loc", arg(mb, "loc")),
                            new TestMb.RecordPair("fork", mb.bool(true)))));
            var seq = mb.pipe(
                    mb.field(arg(mb, "xx"), mb.str("target")),
                    mb.field(mb.evalTarget(), mb.str("seq")),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("loc", arg(mb, "loc")),
                            new TestMb.RecordPair(
                                    "entries",
                                    mb.call(
                                            mb.field(mb.call(mb.typesList(), mb.typesCode()), mb.str("new")),
                                            mb.tupleOf(
                                                    mb.field(mb.scopeUse("__r"), mb.str("code")),
                                                    mb.scopeUse("__s")))))));
            holdBind = mb.seqOf(
                    mb.bind("__s", mb.erValue(speculative)),
                    mb.bind("__r", mb.erValue(defaultBind)),
                    mb.return_(eresultOk(
                            mb,
                            mb.typesBindResult(),
                            mb.call(
                                    mb.evalBindResult(),
                                    mb.recordOf(TList.of(
                                            new TestMb.RecordPair("code", mb.erValue(seq)),
                                            new TestMb.RecordPair(
                                                    "binding", mb.field(mb.scopeUse("__r"), mb.str("binding")))))))));
        }
        SourceExpr rootUse;
        {
            var holdType = mb.call(
                    mb.lower(mb.scopeUse("hold_new")),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("setter", arg(mb, "setter")),
                            new TestMb.RecordPair(
                                    "tag",
                                    (mb.call(mb.field(inner(mb, "uses"), mb.str("to_string")), mb.tupleOf()))))));
            var emptyCode = mb.field(
                    mb.erValue(mb.call(
                            mb.evalConstEval(),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("xx", arg(mb, "xx")),
                                    new TestMb.RecordPair("loc", arg(mb, "loc")),
                                    new TestMb.RecordPair("staged", mb.stage(mb.as(mb.str(""), mb.typesString()))))))),
                    mb.str("code"));
            rootUse = mb.seqOf(
                    (mb.pipe(
                            arg(mb, "setter"),
                            mb.field(typesBindingSetter(mb), mb.str("set")),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("xx", arg(mb, "xx")),
                                    new TestMb.RecordPair("loc", arg(mb, "loc")),
                                    new TestMb.RecordPair(
                                            "new_binding",
                                            rbNew(
                                                    mb,
                                                    inner(mb, "report"),
                                                    mb.operatorAdd(
                                                            inner(mb, "uses"), mb.as(mb.num(1.0), mb.typesLong())),
                                                    (mb.call(
                                                            mb.field(optSetterType(mb), mb.str("some")),
                                                            arg(mb, "setter"))))),
                                    new TestMb.RecordPair("drop_modified", mb.bool(false)))))),
                    mb.return_(mb.eresultCveOk(mb.erValue(mb.call(
                            mb.evalCodevalueDynamic(),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("loc", arg(mb, "loc")),
                                    new TestMb.RecordPair("code", emptyCode),
                                    new TestMb.RecordPair("type", holdType))))))));
        }
        SourceExpr rootDrop;
        {
            var selfState = matchOpt(
                    mb,
                    inner(mb, "self_setter"),
                    "s",
                    matchOpt(
                            mb,
                            setterGet(mb, mb.scopeUse("s")),
                            "b",
                            push(mb, mb.scopeUse("parts"), mb.str("self_some")),
                            push(mb, mb.scopeUse("parts"), mb.str("self_none"))),
                    push(mb, mb.scopeUse("parts"), mb.str("self_unset")));
            rootDrop = mb.seqOf(
                    mb.bind("parts", strList(mb, mb.str("root"), join(mb, inner(mb, "report")))),
                    selfState,
                    mb.bind("msg", join(mb, mb.scopeUse("parts"))),
                    mb.return_(logStaged(mb, "msg")));
        }
        SourceExpr rootBind;
        {
            rootBind = mb.seqOf(mb.return_(eresultOk(
                    mb,
                    mb.typesBindResult(),
                    mb.call(
                            mb.evalBindResult(),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("code", mb.field(arg(mb, "cv"), mb.str("code"))),
                                    new TestMb.RecordPair(
                                            "binding",
                                            rbNew(
                                                    mb,
                                                    strList(mb, mb.str("root")),
                                                    mb.as(mb.num(0.0), mb.typesLong()),
                                                    (mb.call(
                                                            mb.field(optSetterType(mb), mb.str("none")),
                                                            mb.tupleOf()))))))))));
        }
        SourceExpr rootFork;
        {
            rootFork = mb.seqOf(
                    mb.bind("copy", strList(mb)),
                    mb.foreach(
                            inner(mb, "report"), mb.str("entry"), push(mb, mb.scopeUse("copy"), mb.scopeUse("entry"))),
                    mb.return_(rbNew(mb, mb.scopeUse("copy"), inner(mb, "uses"), inner(mb, "self_setter"))));
        }
        SourceExpr bindingMethods;
        {
            bindingMethods = mb.call(
                    mb.field(mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())), mb.str("new")),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("use", mb.stage(rootUse)),
                            new TestMb.RecordPair("drop", mb.stage(rootDrop)),
                            new TestMb.RecordPair("fork", mb.stage(rootFork)),
                            new TestMb.RecordPair(
                                    "merge",
                                    mb.stage(mb.seqOf(
                                            mb.return_(eresultOk(mb, mb.evalBinding(), mb.scopeUse("outer")))))))));
        }
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind(
                                "root_type",
                                mb.lower(mb.call(
                                        mb.lower(mb.seqOf(
                                                mb.bind("sd", mb.call(mb.define(), mb.tupleOf())),
                                                mb.bind(
                                                        "rb",
                                                        mb.call(
                                                                mb.field(mb.scopeUse("sd"), mb.str("object")),
                                                                mb.str("RootBinding"))),
                                                mb.call(
                                                        mb.field(mb.scopeUse("rb"), mb.str("impl")),
                                                        mb.recordOf(
                                                                TList.of(
                                                                        new TestMb.RecordPair(
                                                                                "inner",
                                                                                mb.recordOf(
                                                                                        TList.of(
                                                                                                new TestMb.RecordPair(
                                                                                                        "report",
                                                                                                        strListType(
                                                                                                                mb)),
                                                                                                new TestMb.RecordPair(
                                                                                                        "uses",
                                                                                                        mb.typesLong()),
                                                                                                new TestMb.RecordPair(
                                                                                                        "self_setter",
                                                                                                        optSetterType(
                                                                                                                mb))))),
                                                                        new TestMb.RecordPair(
                                                                                "description", mb.optNoneString())))),
                                                rootFunc(mb, "get_report", strListType(mb), "report"),
                                                rootFunc(mb, "get_uses", mb.typesLong(), "uses"),
                                                rootFunc(mb, "get_self_setter", optSetterType(mb), "self_setter"),
                                                mb.bind(
                                                        "hold_new",
                                                        makeCanaryConstructor(
                                                                mb,
                                                                "Hold",
                                                                "hold_dropped",
                                                                canaryBindingDynamic(mb),
                                                                TList.of(),
                                                                Opt.some(holdBind),
                                                                mb.recordOf(
                                                                        TList.of(
                                                                                new TestMb.RecordPair(
                                                                                        "setter",
                                                                                        typesBindingSetter(mb)),
                                                                                new TestMb.RecordPair(
                                                                                        "tag", mb.typesString()))),
                                                                Opt.some(holdDrop),
                                                                Opt.some("sd"))),
                                                mb.call(
                                                        mb.field(mb.scopeUse("rb"), mb.str("impl_interface")),
                                                        mb.recordOf(
                                                                TList.of(
                                                                        new TestMb.RecordPair(
                                                                                "iface_ref", mb.evalBinding()),
                                                                        new TestMb.RecordPair(
                                                                                "record", bindingMethods)))),
                                                mb.bind(
                                                        "root_new",
                                                        makeCanaryConstructor(
                                                                mb,
                                                                "Root",
                                                                "root_value_dropped",
                                                                canaryBindingDynamic(mb),
                                                                TList.of(),
                                                                Opt.some(rootBind),
                                                                mb.tupleOf(),
                                                                Opt.none(),
                                                                Opt.some("sd"))),
                                                mb.call(mb.field(mb.scopeUse("sd"), mb.str("finish")), mb.tupleOf()),
                                                mb.return_(mb.scopeUse("root_new")))),
                                        mb.tupleOf()))),
                        mb.bind("r", (mb.as(mb.as(mb.str("x"), mb.typesString()), mb.scopeUse("root_type")))),
                        mb.scopeUse("r"),
                        mb.seqOf(mb.bind("hb", mb.scopeUse("r")), mb.call(mb.log(), mb.str("in_seq"))),
                        mb.bind("h2", mb.scopeUse("r")),
                        mb.bind("h3", mb.scopeUse("r")),
                        mb.call(mb.log(), mb.str("after")))));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        var expected = TList.of(
                "hold 0 resolved",
                "root root 0 self_none",
                "in_seq",
                "hold 1 resolved",
                "root root 0 1 self_none",
                "hold 2 resolved",
                "root root 0 1 2 self_none",
                "after",
                "hold 3 resolved",
                "hold 2 resolved",
                "root root 0 1 3 2 self_none");
        assertEquals(String.join(" / ", expected), String.join(" / ", messages));
    }
}
