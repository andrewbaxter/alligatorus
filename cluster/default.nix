# Disk images for the cluster nodes (non-flake):
#
#   nix-build cluster -A worker.image     # result/alligatorus-worker.raw
#   nix-build cluster -A control.image    # result/alligatorus-control.raw
#   at flash /dev/sdX --image result/alligatorus-worker.raw --init --role worker ...
#
# Each node is two disks: the OS disk written by `at flash` (this image) and a data disk, which the node formats
# itself on first boot as a LUKS volume (volumesetup: the largest unused non-USB disk) and mounts at
# /var/lib/alligatorus/data. A worker's disk key comes from the control node over the cluster protocol, so a worker
# disk on its own is unreadable and a worker's data dies with its registration; the control node asks for its
# passphrase on the console at boot (systemd-ask-password), so the cache and the worker keys are unreadable without an
# operator. Nothing on the OS disk is secret except the metadata partition (identity key and config, written by
# `at flash`, never by nix).
#
# Boot sequencing is puteron's (systemd only starts puteron): meta-read → [disk-key] → volumesetup → <role>.
# The <role> process runs as the `alligatorus` user; everything before it needs root (block devices, mounts).
#
# Jobs on a worker run in cgroups (v2) under puteron.service/jobs, which the role script creates and hands to the
# alligatorus user before dropping privileges: systemd delegates the service's cgroup subtree (Delegate) and keeps
# puteron itself in a leaf (DelegateSubgroup) so controllers can be enabled for the children. The worker's own
# process sits in jobs/worker, so it may move the children it starts into jobs/job-N (the common ancestor is its
# own). `at flash` writes the same path into worker.json (ClusterFlash.WORKER_JOBS_CGROUP).
#
# Partitions by GPT label: allig-esp (boot), allig-root-<role> (the OS; the label carries the role so `at flash`
# refuses the wrong image), allig-meta (64M raw metadata). The data disk carries no partition table: volumesetup
# formats the whole device.
#
# The nix store on the OS disk grows when `exec` realizes a nixpkgs pin that is not already in the image. The
# toolchains the ecosystem pins (and the pinned nixpkgs source itself) are part of the image closure so the common
# case needs no download, and nix garbage-collects automatically when the disk runs low (min-free / max-free).
{
  system ? builtins.currentSystem,
}:
let
  pin = import ./nixpkgs-pin.nix;
  pkgs = import pin.nixpkgs { inherit system; };
  lib = pkgs.lib;
  alligatorus = pkgs.callPackage ../package.nix { };
  puteronSrc = builtins.fetchTarball {
    url = "https://github.com/andrewbaxter/puteron/archive/26e0bd442104d42f016d6caef683b0887ff82fc8.tar.gz";
    sha256 = "05f3rj3vwp3vq84j5krvzgap15m89k3wqdbps6mk1j8xrcyja7ax";
  };
  volumesetupSrc = builtins.fetchTarball {
    url = "https://github.com/andrewbaxter/volumesetup/archive/b5f5daa7922f7d136796e55b4f9260e36f3cdafe.tar.gz";
    sha256 = "1ixf0qqqrkp194f9yd2pmjan1mrn5nlxf83qzcx31a7cjqwl2nix";
  };
  controlPort = 7301;
  jobsCgroup = "/sys/fs/cgroup/system.slice/puteron.service/jobs";
  dataDir = "/var/lib/alligatorus/data";
  runDir = "/run/alligatorus";
  # The packages the ecosystem's `exec` pins name (ecosystem/code/core/nixpkgs_pin.atz), evaluated from the same
  # pinned nixpkgs, so the store paths `exec` realizes on a node are already in the image.
  execPins = with pkgs; [
    jdk21
    llvm_22
    clang
    lld
    pkgsCross.wasi32.stdenv.cc
    bash
    coreutils
    gnused
  ];
  node =
    role:
    let
      nixos = import "${pin.nixpkgs}/nixos" {
        inherit system;
        configuration =
          {
            config,
            pkgs,
            modulesPath,
            ...
          }:
          let
            closure = pkgs.closureInfo {
              rootPaths = [
                config.system.build.toplevel
                pin.nixpkgs
              ]
              ++ execPins;
            };
            at = "${alligatorus}/bin/alligatorus";
            # The role process: owns its data and run directories, drops to the alligatorus user.
            roleScript = pkgs.writeShellScript "alligatorus-${role}" (
              ''
                set -eu
                chown -R alligatorus:alligatorus ${dataDir} ${runDir}
                # The role process and its job children realize `exec` pins with nix-build and run tools from the
                # store; a systemd service PATH has neither nix nor a shell.
                export PATH=${
                  lib.makeBinPath [
                    config.nix.package
                    pkgs.coreutils
                    pkgs.bash
                  ]
                }:$PATH
              ''
              + lib.optionalString (role == "worker") ''
                # Job cgroups from an earlier run of this script (a restart) are killed and removed first.
                for old in ${jobsCgroup}/job-*; do
                  [ -d "$old" ] || continue
                  echo 1 > "$old/cgroup.kill"
                  while [ -s "$old/cgroup.procs" ]; do sleep 0.1; done
                  rmdir "$old"
                done
                mkdir -p ${jobsCgroup}/worker
                echo "+memory +cpu +pids" > ${dirOf jobsCgroup}/cgroup.subtree_control
                echo "+memory +cpu +pids" > ${jobsCgroup}/cgroup.subtree_control
                echo $$ > ${jobsCgroup}/worker/cgroup.procs
                chown -R alligatorus:alligatorus ${jobsCgroup}
              ''
              + ''
                exec ${pkgs.util-linux}/bin/setpriv --reuid=alligatorus --regid=alligatorus --init-groups \
                  --inh-caps=-all ${at} ${role} ${runDir}/${role}.json
              ''
            );
            volumesetupEncryption =
              if role == "control" then
                {
                  direct_key = {
                    key_mode = "password";
                  };
                }
              else
                {
                  direct_key = {
                    key_mode = {
                      file = "${runDir}/diskkey";
                    };
                  };
                };
          in
          {
            imports = [
              "${modulesPath}/image/repart.nix"
              "${puteronSrc}/source/module.nix"
              "${volumesetupSrc}/source/module.nix"
            ];
            system.stateVersion = lib.versions.majorMinor lib.version;
            nixpkgs.hostPlatform = system;
            boot.loader.grub.enable = false;
            boot.initrd.systemd.enable = true;
            # Storage and input drivers for real machines and for qemu/KVM (virtio); NixOS's default initrd module
            # list has neither.
            boot.initrd.availableKernelModules = [
              "virtio_pci"
              "virtio_blk"
              "virtio_scsi"
              "virtio_net"
              "nvme"
              "ahci"
              "sd_mod"
              "xhci_pci"
              "usb_storage"
              "usbhid"
            ];
            # The last console= is /dev/console: systemd's boot output goes to serial, which is what a headless rack
            # node has.
            boot.kernelParams = [
              "console=tty0"
              "console=ttyS0"
            ];
            boot.uki.name = "alligatorus-${role}";
            boot.postBootCommands = ''
              if [ -f /nix-path-registration ]; then
                ${config.nix.package}/bin/nix-store --load-db < /nix-path-registration && rm /nix-path-registration
              fi
            '';
            fileSystems."/" = {
              device = "/dev/disk/by-partlabel/allig-root-${role}";
              fsType = "ext4";
            };
            fileSystems."/boot" = {
              device = "/dev/disk/by-partlabel/allig-esp";
              fsType = "vfat";
            };
            networking.useDHCP = true;
            networking.hostName = "alligatorus-${role}";
            networking.firewall.allowedTCPPorts = lib.optional (role == "control") controlPort;
            nix.settings = {
              experimental-features = [ "nix-command" ];
              min-free = 1024 * 1024 * 1024;
              max-free = 3 * 1024 * 1024 * 1024;
            };
            users.groups.alligatorus = { };
            users.users.alligatorus = {
              isSystemUser = true;
              group = "alligatorus";
              home = dataDir;
            };
            environment.systemPackages = [ alligatorus ];
            # A headless node's only diagnostic port is the serial console: mirror the journal there, task output
            # included (puteron logs its tasks through syslog).
            services.journald.extraConfig = ''
              ForwardToConsole=yes
              MaxLevelConsole=debug
            '';
            systemd.tmpfiles.rules = [ "d ${runDir} 0700 root root -" ];
            puteron.enable = true;
            puteron.debug = true;
            # puteron launches every task through `setsid` found on its own PATH; its package wraps a kbd path that
            # has no setsid, and a NixOS service PATH has no util-linux, so give it the real one.
            systemd.services.puteron.path = [ pkgs.util-linux ];
            systemd.services.puteron.serviceConfig = {
              Delegate = "memory cpu pids";
              DelegateSubgroup = "supervisor";
            };
            puteron.environment = {
              keep = {
                PATH = true;
              };
              add = {
                TMPDIR = "${dataDir}/tmp";
                ALLIG_CACHE_DIR = "${dataDir}/cache";
              };
            };
            volumesetup.config = {
              mountpoint = dataDir;
              encryption = volumesetupEncryption;
              ensure_dirs = [
                "tmp"
                "cache"
                "disk-keys"
              ];
            };
            puteron.tasks = {
              meta-read = {
                type = "short";
                restart_delay = "5s";
                command.line = [
                  at
                  "meta-read"
                  "/dev/disk/by-partlabel/allig-meta"
                  runDir
                ];
              };
              volumesetup = {
                restart_delay = "5s";
                upstream = {
                  ${if role == "worker" then "disk-key" else "meta-read"} = "strong";
                };
              };
              ${role} = {
                type = "long";
                default_on = true;
                restart_delay = "5s";
                upstream = {
                  volumesetup = "strong";
                };
                command.line = [ "${roleScript}" ];
              };
            }
            // lib.optionalAttrs (role == "worker") {
              disk-key = {
                type = "short";
                restart_delay = "5s";
                upstream = {
                  meta-read = "strong";
                };
                command.line = [
                  at
                  "worker-diskkey"
                  "${runDir}/worker.json"
                  "${runDir}/diskkey"
                ];
              };
            };
            image.repart = {
              name = "alligatorus-${role}";
              partitions = {
                "10-esp" = {
                  contents = {
                    "/EFI/BOOT/BOOTX64.EFI".source = "${pkgs.systemd}/lib/systemd/boot/efi/systemd-bootx64.efi";
                    "/EFI/Linux/${config.system.boot.loader.ukiFile}".source = "${config.system.build.uki}/${config.system.boot.loader.ukiFile}";
                  };
                  repartConfig = {
                    Type = "esp";
                    Format = "vfat";
                    Label = "allig-esp";
                    SizeMinBytes = "256M";
                  };
                };
                "20-root" = {
                  storePaths = [
                    config.system.build.toplevel
                    pin.nixpkgs
                  ]
                  ++ execPins;
                  contents."/nix-path-registration".source = "${closure}/registration";
                  repartConfig = {
                    Type = "root";
                    Format = "ext4";
                    Label = "allig-root-${role}";
                    SizeMinBytes = if role == "worker" then "10G" else "8G";
                  };
                };
                "30-meta" = {
                  repartConfig = {
                    Type = "linux-generic";
                    Label = "allig-meta";
                    SizeMinBytes = "64M";
                    SizeMaxBytes = "64M";
                  };
                };
              };
            };
          };
      };
    in
    {
      image = nixos.config.system.build.image;
      toplevel = nixos.config.system.build.toplevel;
    };
in
{
  inherit alligatorus pin;
  worker = node "worker";
  control = node "control";
}
