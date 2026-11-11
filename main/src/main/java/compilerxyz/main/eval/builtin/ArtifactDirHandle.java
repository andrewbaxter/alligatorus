package compilerxyz.main.eval.builtin;

import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.TList;

public record ArtifactDirHandle(ArtifactDir files, TList<String> directories) implements SafeJsonSerializable {}
