package compilerxyz.main.eval.builtin;

import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactFileHandle(byte[] bytes) implements SafeJsonSerializable {}
