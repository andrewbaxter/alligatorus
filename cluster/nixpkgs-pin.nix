# The nixpkgs revision the cluster images and the ecosystem's `exec` pins build from. Pin by revision and
# hash, never by channel, so a compile's toolchain is a fixed input. Update with
#   nix-prefetch-url --unpack https://github.com/NixOS/nixpkgs/archive/<rev>.tar.gz
rec {
  rev = "f3a73bcf5d1c5b75a66cf35a48957e30d41d647a";
  url = "https://github.com/NixOS/nixpkgs/archive/${rev}.tar.gz";
  sha256 = "1w9mxci1wr015v8cgmqibwwb6nx9lqpi51jimkl61fylhbn7snx9";
  nixpkgs = builtins.fetchTarball { inherit url sha256; };
}
