package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindOk;
import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindingDynamic;
import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryConstructor;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0255DropAfterControlEndTest {
    private static SourceExpr arg(TestMb mb, String key) {
        return mb.field(mb.scopeUse("arg"), mb.str(key));
    }

    private static SourceExpr inner(TestMb mb, String key) {
        return mb.field(mb.scopeUse("inner"), mb.str(key));
    }

    private static SourceExpr eresultOk(TestMb mb, SourceExpr type, SourceExpr value) {
        return mb.call(mb.field(mb.call(mb.typesEresult(), type), mb.str("ok")), value);
    }

    private static SourceExpr one(TestMb mb) {
        return mb.as(mb.num(1.0), mb.typesLong());
    }

    private static SourceExpr fbNew(TestMb mb, SourceExpr name, SourceExpr flag) {
        return mb.call(
                mb.lower(mb.field(mb.scopeUse("fb"), mb.str("new"))),
                mb.recordOf(TList.of(new TestMb.RecordPair("name", name), new TestMb.RecordPair("flag", flag))));
    }

    private static SourceExpr flaggedType(TestMb mb) {
        SourceExpr use;
        {
            var emptyValue = mb.erValue(mb.call(
                    mb.evalConstEval(),
                    mb.recordOf(TList.of(
                            new TestMb.RecordPair("xx", arg(mb, "xx")),
                            new TestMb.RecordPair("loc", arg(mb, "loc")),
                            new TestMb.RecordPair("staged", mb.stage(mb.as(mb.str(""), mb.typesString())))))));
            var toggled = mb.operatorSub(one(mb), inner(mb, "flag"));
            use = mb.seqOf(
                    mb.setDone(mb.pipe(
                            arg(mb, "setter"),
                            mb.field(mb.builtin("eval", "binding_setter"), mb.str("set")),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("xx", arg(mb, "xx")),
                                    new TestMb.RecordPair("loc", arg(mb, "loc")),
                                    new TestMb.RecordPair("new_binding", fbNew(mb, inner(mb, "name"), toggled)),
                                    new TestMb.RecordPair("drop_modified", mb.bool(false)))))),
                    mb.return_(mb.eresultCveOk(mb.evalRetag(arg(mb, "loc"), emptyValue, mb.typesString()))));
        }
        SourceExpr drop;
        {
            var flaggedErr = mb.call(
                    mb.field(mb.call(mb.typesEresult(), mb.call(mb.typesOption(), mb.typesCodeValue())), mb.str("err")),
                    mb.tupleOf(arg(mb, "loc"), mb.str("dropped while flagged")));
            drop = mb.seqOf(
                    mb.bind(
                            "msg",
                            mb.call(
                                    mb.field(
                                            mb.call(
                                                    mb.field(mb.call(mb.typesList(), mb.typesString()), mb.str("new")),
                                                    mb.tupleOf(mb.str("dropped"), inner(mb, "name"))),
                                            mb.str("join")),
                                    mb.str(" "))),
                    mb.return_(mb.ifOf(
                            TList.of(new TestMb.Branch(mb.operatorEq(inner(mb, "flag"), one(mb)), flaggedErr)),
                            Opt.some(mb.constEvalDropCode(mb.call(
                                    mb.evalConstEval(),
                                    mb.recordOf(TList.of(
                                            new TestMb.RecordPair("xx", arg(mb, "xx")),
                                            new TestMb.RecordPair("loc", arg(mb, "loc")),
                                            new TestMb.RecordPair(
                                                    "staged",
                                                    mb.stage(mb.call(mb.log(), mb.lower(mb.scopeUse("msg")))))))))))));
        }
        SourceExpr bind;
        {
            bind = mb.seqOf(mb.return_(eresultOk(
                    mb,
                    mb.typesBindResult(),
                    mb.call(
                            mb.evalBindResult(),
                            mb.recordOf(TList.of(
                                    new TestMb.RecordPair("code", mb.field(arg(mb, "cv"), mb.str("code"))),
                                    new TestMb.RecordPair(
                                            "binding",
                                            fbNew(mb, mb.str("r"), mb.as(mb.num(0.0), mb.typesLong())))))))));
        }
        var bindingMethods = mb.call(
                mb.field(mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())), mb.str("new")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("use", mb.stage(use)),
                        new TestMb.RecordPair("drop", mb.stage(drop)),
                        new TestMb.RecordPair("fork", mb.stage(mb.seqOf(mb.return_(mb.scopeUse("outer"))))),
                        new TestMb.RecordPair(
                                "merge",
                                mb.stage(mb.seqOf(
                                        mb.return_(eresultOk(mb, mb.evalBinding(), mb.scopeUse("outer")))))))));
        return mb.lower(mb.call(
                mb.lower(mb.seqOf(
                        mb.bind("sd", mb.call(mb.define(), mb.tupleOf())),
                        mb.bind("fb", mb.call(mb.field(mb.scopeUse("sd"), mb.str("object")), mb.str("FlagBinding"))),
                        mb.call(
                                mb.field(mb.scopeUse("fb"), mb.str("impl")),
                                mb.recordOf(TList.of(
                                        new TestMb.RecordPair(
                                                "inner",
                                                mb.recordOf(TList.of(
                                                        new TestMb.RecordPair("name", mb.typesString()),
                                                        new TestMb.RecordPair("flag", mb.typesLong())))),
                                        new TestMb.RecordPair("description", mb.optNoneString())))),
                        mb.call(
                                mb.field(mb.scopeUse("fb"), mb.str("impl_interface")),
                                mb.recordOf(TList.of(
                                        new TestMb.RecordPair("iface_ref", mb.evalBinding()),
                                        new TestMb.RecordPair("record", bindingMethods)))),
                        mb.bind(
                                "flagged_new",
                                makeCanaryConstructor(
                                        mb,
                                        "Flagged",
                                        "flagged_value_dropped",
                                        canaryBindOk(mb, canaryBindingDynamic(mb)),
                                        TList.of(),
                                        Opt.some(bind),
                                        mb.tupleOf(),
                                        Opt.none(),
                                        Opt.some("sd"))),
                        mb.call(mb.field(mb.scopeUse("sd"), mb.str("finish")), mb.tupleOf()),
                        mb.return_(mb.scopeUse("flagged_new")))),
                mb.tupleOf()));
    }

    private static SourceExpr bindR(TestMb mb) {
        return mb.bind("r", mb.as(mb.as(mb.str("x"), mb.typesString()), mb.scopeUse("flagged_type")));
    }

    private static SourceExpr toggleAndReturn(TestMb mb) {
        return mb.seqOf(mb.bind("_", mb.scopeUse("r")), mb.returnLabel("m"));
    }

    private static SourceExpr matchR(TestMbShorthand e, SourceExpr option, SourceExpr some, SourceExpr none) {
        return e.matchOf(option, "_", e.p("some", some), e.p("none", none));
    }

    private static TMap<String, SourceModule> modules(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    @Test
    public void test00000EveryArmReturnsDropsOncePerExit() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var strT = mb.typesString();
        var res = compileOk(modules(TList.of(
                mb.bind("flagged_type", flaggedType(mb)),
                mb.labeled(
                        "m",
                        mb.seqOf(
                                bindR(mb),
                                mb.bind("_", mb.scopeUse("r")),
                                matchR(e, e.optSome(strT, e.dstr("v")), toggleAndReturn(mb), toggleAndReturn(mb)))),
                mb.call(mb.log(), mb.str("between")),
                mb.labeled(
                        "m",
                        mb.seqOf(
                                bindR(mb),
                                mb.bind("_", mb.scopeUse("r")),
                                matchR(e, e.optNone(strT), toggleAndReturn(mb), toggleAndReturn(mb)))),
                mb.call(mb.log(), mb.str("after")))));
        assertEquals(
                String.join(" / ", TList.of("dropped r", "between", "dropped r", "after")),
                String.join(" / ", messages(res)));
    }

    @Test
    public void test00100FallingThroughArmDropsAtReachableEnd() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var strT = mb.typesString();
        var res = compileOk(modules(TList.of(
                mb.bind("flagged_type", flaggedType(mb)),
                mb.labeled(
                        "m",
                        mb.seqOf(
                                bindR(mb),
                                mb.bind("_", mb.scopeUse("r")),
                                matchR(
                                        e,
                                        e.optSome(strT, e.dstr("v")),
                                        toggleAndReturn(mb),
                                        mb.seqOf(mb.bind("_", mb.scopeUse("r")))),
                                mb.call(mb.log(), mb.str("end_some")))),
                mb.labeled(
                        "m",
                        mb.seqOf(
                                bindR(mb),
                                mb.bind("_", mb.scopeUse("r")),
                                matchR(
                                        e,
                                        e.optNone(strT),
                                        toggleAndReturn(mb),
                                        mb.seqOf(mb.bind("_", mb.scopeUse("r")))),
                                mb.call(mb.log(), mb.str("end_none")))),
                mb.call(mb.log(), mb.str("after")))));
        assertEquals(
                String.join(" / ", TList.of("dropped r", "end_none", "dropped r", "after")),
                String.join(" / ", messages(res)));
    }

    @Test
    public void test00200ReachableEndStillChecked() {
        var mb = new TestMb();
        var gx = Helpers.newGx(modules(TList.of(
                mb.bind("flagged_type", flaggedType(mb)),
                mb.labeled("m", mb.seqOf(bindR(mb), mb.bind("_", mb.scopeUse("r")))),
                mb.call(mb.log(), mb.str("after")))));
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        boolean flagged = false;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile must fail");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {
                for (var error : result.error()) {
                    if (error.toString().contains("dropped while flagged")) flagged = true;
                }
            }
        }
        assertTrue(flagged, "the reachable drop must report the flag");
    }
}
