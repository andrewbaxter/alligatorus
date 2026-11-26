# Builds the alligatorus compiler as a nix package.
#
#   nix-build build.nix
#   result/bin/alligatorus build <path.at>
#   result/bin/at run <path.at> [args...]
#
# Only the files the maven build reads are staged, so unrelated changes in the
# repository don't invalidate the build. The lint module is left out of the
# reactor (its pom is staged only so maven can read the reactor). The wrapper puts on PATH what the
# ecosystem's in-language builds run through the `exec` builtin: clang (compiles llvm IR and the browser
# runtime's upstream C), lld (wasm-ld links browser modules), llvm 22's opt and llc (the heap-check test
# layers and the browser runtime's IR), the wasm32-unknown-wasi clang driver (WASI apps), sed (musl's
# mkalltypes.sed), git (git remote sources are fetched with it), wasmtime (runs WASI apps) and postgresql
# (the ecosystem's postgres test makes a server with initdb, pg_ctl and psql). LIBRARY_PATH carries
# libpipewire, libsqlite3 and libuv (apps that declare those libraries link and run) and LLVM's
# compiler-rt builtins for wasm32 (the browser runtime's long double arithmetic).
{
  lib,
  maven,
  jdk21,
  clang,
  lld,
  llvm_22,
  gnused,
  pkgsCross,
  wasmtime,
  git,
  postgresql_17,
  pipewire,
  sqlite,
  libuv,
  makeWrapper,
  rustPlatform,
}:
let
  # The language server protocol's Java bindings are generated at build time from
  # the schema merman owns (merman/langserver/schema.json, the merman submodule).
  schemask = rustPlatform.buildRustPackage {
    pname = "schemask";
    version = "0.2.1";
    src = ./schemask/source;
    cargoLock.lockFile = ./schemask/source/Cargo.lock;
    doCheck = false;
  };
in
maven.buildMavenPackage rec {
  pname = "alligatorus";
  version = "0.0.0";

  src = lib.fileset.toSource {
    root = ./.;
    fileset = lib.fileset.unions [
      ./pom.xml
      ./.mvn
      ./prelude/pom.xml
      ./prelude/src
      ./codegen/pom.xml
      ./codegen/src
      ./main/pom.xml
      ./main/src
      ./lint/pom.xml
      ./merman/langserver/schema.json
    ];
  };

  mvnJdk = jdk21;
  nativeBuildInputs = [
    jdk21
    makeWrapper
    schemask
  ];
  mvnParameters = lib.escapeShellArgs [
    "-pl"
    "main"
    "-am"
    "-Dspotless.check.skip=true"
    "dependency:copy-dependencies"
    "-DincludeScope=runtime"
  ];
  mvnHash = "sha256-opS22PNssKv+QF226/5SGK6qn6iI9ChtNtiVqSAtcEg=";
  doCheck = false;

  installPhase = ''
    runHook preInstall
    mkdir -p $out/share/alligatorus $out/bin
    cp main/target/allig3-main-*.jar main/target/dependency/*.jar $out/share/alligatorus/
    makeWrapper ${jdk21}/bin/java $out/bin/alligatorus \
      --prefix PATH : ${lib.makeBinPath [ clang lld llvm_22 pkgsCross.wasi32.stdenv.cc gnused git wasmtime postgresql_17 ]} \
      --prefix LIBRARY_PATH : ${lib.makeLibraryPath [ pipewire sqlite libuv ]}:${pkgsCross.wasi32.llvmPackages_21.compiler-rt}/lib/wasi \
      --add-flag -cp \
      --add-flag "$out/share/alligatorus/*" \
      --add-flag compilerxyz.main.langhelp.Main
    ln -s alligatorus $out/bin/at
    runHook postInstall
  '';

  meta = {
    description = "The alligatorus compiler";
    mainProgram = "alligatorus";
    platforms = lib.platforms.linux;
  };
}
