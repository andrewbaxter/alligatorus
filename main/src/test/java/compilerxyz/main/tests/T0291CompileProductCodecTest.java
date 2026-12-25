package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.CallEdge;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.LogEntry;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import org.junit.jupiter.api.Test;

public final class T0291CompileProductCodecTest {
    private static StatementSite site(long source, long expr) {
        return new StatementSite(new SourceId(source), expr);
    }

    @Test
    public void test02910ResRoundTrip() throws IOException {
        var codec = new CompileProductCodec();
        var artifact =
                new Artifact.Ref(new ArtifactIdSource(new CompileId(new CompileConfigId(3), new SourceId(7)), 2));
        var res = new CompileRes(
                10,
                25,
                TList.of(new LogEntry(11, "first"), new LogEntry(12, "second")),
                true,
                new CompileResResult.Ok(Opt.some(artifact)));
        var text = JsonValues.serialize(codec.compileProductCodecResToValue(res));
        var back = codec.compileProductCodecResFromValue(JsonValues.parse(text));
        assertEquals(res.toString(), back.toString());
        var none = new CompileRes(1, 2, TList.of(), false, new CompileResResult.Ok(Opt.none()));
        var noneBack = codec.compileProductCodecResFromValue(
                JsonValues.parse(JsonValues.serialize(codec.compileProductCodecResToValue(none))));
        assertEquals(none.toString(), noneBack.toString());
    }

    @Test
    public void test02911BindsRoundTrip() throws IOException {
        var codec = new CompileProductCodec();
        var binds = new TMap<BindSite, BindUse>();
        binds.put(new BindSite(new SourceId(1), 4), new BindUse(true, false, true));
        binds.put(new BindSite(new SourceId(2), 9), BindUse.NONE);
        binds.put(new BindSite(new SourceId(2), 10), new BindUse(true, true, true));
        var back = codec.compileProductCodecBindsFromValue(
                JsonValues.parse(JsonValues.serialize(codec.compileProductCodecBindsToValue(binds))));
        assertEquals(binds.size(), back.size());
        for (var e : binds.entrySet()) {
            assertEquals(Opt.some(e.getValue()), back.getOpt(e.getKey()));
        }
    }

    @Test
    public void test02912SitesAndCallsRoundTrip() throws IOException {
        var codec = new CompileProductCodec();
        var sites = new TSet<StatementSite>();
        sites.add(site(1, 30));
        sites.add(site(1, 5));
        sites.add(site(1, 12));
        sites.add(site(4, 0));
        sites.add(site(4, 100000));
        var back = codec.compileProductCodecSitesFromValue(
                JsonValues.parse(JsonValues.serialize(codec.compileProductCodecSitesToValue(sites))));
        var count = 0;
        for (var s : back) {
            assertTrue(sites.contains(s), "unexpected site " + s);
            count++;
        }
        assertEquals(5, count);
        var calls = new TSet<CallEdge>();
        calls.add(new CallEdge(site(1, 5), site(2, 7)));
        calls.add(new CallEdge(site(1, 5), site(2, 8)));
        calls.add(new CallEdge(site(3, 1), site(1, 5)));
        var callsBack = codec.compileProductCodecCallsFromValue(
                JsonValues.parse(JsonValues.serialize(codec.compileProductCodecCallsToValue(calls))));
        var callCount = 0;
        for (var c : callsBack) {
            assertTrue(calls.contains(c), "unexpected call " + c);
            callCount++;
        }
        assertEquals(3, callCount);
    }
}
