# The toolchains the compiler's in-language builds and the ecosystem's tests run through `exec`: one environment,
# built with `nix-build toolchain.nix -o <checkout>/.work-toolchain` by tools/at on first use (the symlink is a GC
# root, so the paths stay valid), and the same lists package.nix puts on the installed wrapper's PATH. `bin` and
# `lib` are the package lists; `env` is the merged tree with $out/etc/fonts.conf pointing at the bundled fonts.
{
  pkgs ? import <nixpkgs> { },
}:
let
  lib = pkgs.lib;
  bin = with pkgs; [
    clang
    lld
    llvm_22
    pkgsCross.wasi32.stdenv.cc
    gnused
    git
    wasmtime
    postgresql_17
    wabt
    binaryen
    chromium
  ];
  libs = with pkgs; [
    pipewire
    sqlite
    libuv
  ];
  wasiRt = "${pkgs.pkgsCross.wasi32.llvmPackages_21.compiler-rt}/lib/wasi";
  fontsConf = pkgs.writeTextDir "etc/fonts.conf" ''
    <?xml version="1.0"?>
    <!DOCTYPE fontconfig SYSTEM "fonts.dtd">
    <fontconfig>
      <dir>${pkgs.dejavu_fonts}/share/fonts</dir>
      <cachedir prefix="xdg">fontconfig</cachedir>
    </fontconfig>
  '';
in
{
  inherit bin libs wasiRt;
  binPath = lib.makeBinPath bin;
  libraryPath = "${lib.makeLibraryPath libs}:${wasiRt}";
  env = pkgs.buildEnv {
    name = "alligatorus-toolchain";
    paths = bin ++ map lib.getLib libs ++ [ fontsConf ];
    pathsToLink = [ "/bin" "/lib" "/etc" "/share" ];
    postBuild = "ln -s ${wasiRt} $out/lib/wasi";
  };
}
