package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindOk;
import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindingDynamic;
import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryConstructor;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0302CallResultBorrowLandingTest {
    private static SourceExpr arg(TestMbShorthand e, String key) {
        return e.fld(e.v("arg"), key);
    }

    private static SourceExpr setterType(TestMbShorthand e) {
        return e.evalBuiltin("binding_setter");
    }

    private static SourceExpr xxLoc(TestMbShorthand e, TestMbShorthand.P... rest) {
        var pairs = new TList<TestMbShorthand.P>();
        pairs.add(e.p("xx", arg(e, "xx")));
        pairs.add(e.p("loc", arg(e, "loc")));
        for (var pair : rest) pairs.add(pair);
        return e.rec(pairs.toArray(TestMbShorthand.P[]::new));
    }

    private static SourceExpr adjustHeld(TestMbShorthand e, double delta) {
        var mb = e.mb;
        var setter = e.fld(e.v("inner"), "setter");
        var root = e.call(mb.mustReinterpret(), e.tup(e.v("b"), e.lower(e.fld(e.v("rb"), "type"))));
        var held = mb.operatorAdd(e.callM0(root, "get_held"), mb.as(e.n(delta), mb.typesLong()));
        var set = mb.setDone(e.pipe(
                setter,
                e.fld(setterType(e), "set"),
                xxLoc(
                        e,
                        e.p("new_binding", e.call(e.lower(e.fld(e.v("rb"), "new")), e.rec(e.p("held", held)))),
                        e.p("drop_modified", e.b(false)))));
        return e.matchOf(
                e.pipe(setter, e.fld(setterType(e), "get"), xxLoc(e)),
                "b",
                e.p("some", set),
                e.p("none", mb.panic(e.s("hold: the owner binding is not in scope"))));
    }

    private static SourceExpr noCode(TestMbShorthand e) {
        return e.call(e.evalBuiltin("code_value_no_value"), e.call(e.evalBuiltin("code_none"), arg(e, "loc")));
    }

    private static SourceExpr emptyString(TestMbShorthand e) {
        return e.mb.erValue(e.call(e.mb.evalConstEval(), xxLoc(e, e.p("staged", e.stage(e.dstr(""))))));
    }

    private static TList<String> run(String calleeArgument) {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = e.seq(
                mb.tryCatchFinally(
                        e.seq(
                                e.let("r", mb.as(e.dstr("x"), e.lowerV("root_type"))),
                                e.let("h", e.call(e.v("r"), e.dstr(calleeArgument))),
                                e.call(e.lowerV("note"), e.dstr("body end"))),
                        Opt.some(new TestMb.Catch("x", mb.typesString(), e.call(e.lowerV("note"), e.v("x")))),
                        Opt.none()),
                e.ret(e.s("done")));

        var cvOk = e.fld(e.call(mb.typesEresult(), mb.typesCodeValue()), "ok");
        var holdRelease = e.seq(
                adjustHeld(e, -1.0),
                e.ret(e.call(
                        e.fld(e.call(mb.typesEresult(), mb.typesCode()), "ok"),
                        e.call(e.evalBuiltin("code_none"), arg(e, "loc")))));
        var holdDrop = e.seq(adjustHeld(e, -1.0), e.ret(e.call(cvOk, noCode(e))));
        var calledCv = mb.erValue(e.call(
                mb.evalConstEval(),
                xxLoc(e, e.p("staged", e.stage(e.call(e.lowerV("callee"), mb.graft(arg(e, "argument"))))))));
        var resultCv = e.call(
                mb.evalCodeValue(),
                e.rec(
                        e.p("code", e.fld(e.v("called"), "code")),
                        e.p("value", e.fld(e.callM0(emptyString(e), "value"), "value"))));
        var holdType = e.call(e.lowerV("hold_new"), e.rec(e.p("setter", e.fld(e.v("inner"), "setter"))));
        var viewCall = e.seq(
                e.let("callee", e.lowerV("maybe_throw_func")),
                e.let("called", calledCv),
                adjustHeld(e, 1.0),
                e.ret(e.call(cvOk, mb.evalRetag(arg(e, "loc"), resultCv, holdType))));
        var viewDrop = e.seq(e.ret(e.call(cvOk, noCode(e))));
        var optionCv = e.call(mb.typesOption(), mb.typesCodeValue());
        var rootDrop = e.seq(
                e.let("note", e.lowerV("note_func")),
                e.ifElse(
                        mb.operatorGt(e.fld(e.v("inner"), "held"), mb.as(e.n(0.0), mb.typesLong())),
                        e.ret(e.call(
                                e.fld(e.call(mb.typesEresult(), optionCv), "err"),
                                e.tup(arg(e, "loc"), e.s("owner dropped while held")))),
                        e.ret(mb.constEvalDropCode(e.call(
                                mb.evalConstEval(),
                                xxLoc(
                                        e,
                                        e.p("staged", e.stage(e.call(e.lowerV("note"), e.dstr("owner dropped"))))))))));
        var rootUse = e.seq(e.ret(mb.eresultCveOk(mb.evalRetag(
                arg(e, "loc"), emptyString(e), e.call(e.lowerV("view_new"), e.rec(e.p("setter", arg(e, "setter"))))))));
        var rootBind = e.seq(e.ret(e.call(
                e.fld(e.call(mb.typesEresult(), mb.typesBindResult()), "ok"),
                e.call(
                        mb.evalBindResult(),
                        e.rec(
                                e.p("code", e.fld(arg(e, "cv"), "code")),
                                e.p(
                                        "binding",
                                        e.call(
                                                e.lower(e.fld(e.v("rb"), "new")),
                                                e.rec(e.p("held", mb.as(e.n(0.0), mb.typesLong()))))))))));
        var libDefs = TList.of(
                e.let("maybe_throw", e.defFunc(e.v("d"), "maybe_throw")),
                e.funcImpl(
                        e.v("maybe_throw"),
                        mb.typesString(),
                        mb.optNoneType(),
                        e.retSome(mb.typesString()),
                        e.stage(e.ifElse(
                                mb.operatorEq(e.v("arg"), e.dstr("boom")),
                                mb.throw_(e.v("arg")),
                                e.call(mb.log(), e.v("arg"))))),
                e.let("note", e.defFunc(e.v("d"), "note")),
                e.funcImpl(
                        e.v("note"),
                        mb.typesString(),
                        mb.optNoneType(),
                        mb.optNoneType(),
                        e.stage(e.call(mb.log(), e.v("arg")))),
                e.let("maybe_throw_func", e.fld(e.v("maybe_throw"), "func")),
                e.let("note_func", e.fld(e.v("note"), "func")),
                e.let("rb", e.defObject(e.v("d"), "RootBinding")),
                e.objectImpl(e.v("rb"), e.rec(e.p("held", mb.typesLong()))),
                e.callM(
                        e.defFunc(e.v("rb"), "get_held"),
                        "impl",
                        e.rec(
                                e.p("arg", e.tup()),
                                e.p("ret", mb.optSomeType(mb.typesLong())),
                                e.p("impl_body", e.stage(e.seq(e.ret(e.fld(e.v("inner"), "held"))))),
                                e.p("exception_type", mb.optNoneType()))),
                e.let(
                        "hold_new",
                        makeCanaryConstructor(
                                mb,
                                "Hold",
                                "hold_dropped",
                                canaryBindOk(mb, canaryBindingDynamic(mb)),
                                TList.of(),
                                Opt.none(),
                                e.rec(e.p("setter", setterType(e))),
                                Opt.some(holdDrop),
                                Opt.some("d"),
                                TList.of(new T0130DropThrowTest.CanaryAspect(
                                        e.evalBuiltin("aspect_place_id"),
                                        e.evalBuiltin("aspect_place"),
                                        TList.of(new TestMb.RecordPair("release", holdRelease)))))),
                e.let(
                        "view_new",
                        makeCanaryConstructor(
                                mb,
                                "View",
                                "view_dropped",
                                canaryBindOk(mb, canaryBindingDynamic(mb)),
                                TList.of(),
                                Opt.none(),
                                e.rec(e.p("setter", setterType(e))),
                                Opt.some(viewDrop),
                                Opt.some("d"),
                                TList.of(new T0130DropThrowTest.CanaryAspect(
                                        e.evalBuiltin("aspect_function_id"),
                                        e.evalBuiltin("aspect_function"),
                                        TList.of(
                                                new TestMb.RecordPair("call", viewCall),
                                                new TestMb.RecordPair(
                                                        "exception_type",
                                                        e.call(
                                                                e.fld(e.call(mb.typesOption(), mb.evalType()), "none"),
                                                                e.tup()))))))),
                e.implInterface(
                        e.v("rb"),
                        mb.evalBinding(),
                        e.p("use", rootUse),
                        e.p("drop", rootDrop),
                        e.p("fork", e.v("outer")),
                        e.p("merge", e.call(e.fld(e.call(mb.typesEresult(), mb.evalBinding()), "ok"), e.v("outer")))),
                e.let(
                        "root_new",
                        makeCanaryConstructor(
                                mb,
                                "Root",
                                "root_value_dropped",
                                canaryBindOk(mb, canaryBindingDynamic(mb)),
                                TList.of(),
                                Opt.some(rootBind),
                                e.tup(),
                                Opt.some(e.seq(e.ret(e.call(cvOk, noCode(e))))),
                                Opt.some("d"))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "lib",
                new SourceModule.V1(TList.of(e.ret(T0303SetBasePendingTest.unwindLib(
                        e,
                        libDefs,
                        TList.of(
                                e.let("root_type", e.call(e.lowerV("root_new"), e.tup())),
                                e.let("note", e.lowerV("note_func"))),
                        body)))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", mb.importExpr(e.s("lib"))),
                        e.call(mb.log(), e.callM(e.v("lib"), "run", e.tup())),
                        e.call(mb.log(), e.s("after")))));
        var out = new TList<String>();
        for (var message : messages(compileOk(modules))) {
            if (!message.startsWith("hook ")) out.add(message);
        }
        return out;
    }

    @Test
    public void test00000BorrowResultOutlivesTheCallWithTheOwnerInScope() {
        var messages = run("ok");
        assertIterableEquals(
                TList.of("ok", "body end", "owner dropped", "done", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00010ThrowingCalleeDropsTheOwnerOnce() {
        var messages = run("boom");
        assertIterableEquals(
                TList.of("owner dropped", "boom", "done", "after"), messages, () -> "got logs=" + messages);
    }
}
