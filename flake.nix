{
  description = "xtdb-skills: XTDB 2.x agent skills for XTQL queries, XTDB 1-to-2 migration, embedded Clojure nodes, history, write path, and storage garbage collection";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-parts = {
      url = "github:hercules-ci/flake-parts";
      inputs.nixpkgs-lib.follows = "nixpkgs";
    };
    systems.url = "github:nix-systems/default";
    # `agent-skills-nix` is the builder library, not a skill — it turns skill
    # directories into installable flakes and aggregates them.
    agent-skills-nix = {
      url = "github:nhooey/agent-skills-nix";
      inputs = {
        nixpkgs.follows = "nixpkgs";
        systems.follows = "systems";
        flake-parts.follows = "flake-parts";
      };
    };
    # The `skill-citations` tool and the `citations-<skill>` checks.
    skill-authoring-skills = {
      url = "github:nhooey/skill-authoring-skills";
      inputs = {
        nixpkgs.follows = "nixpkgs";
        systems.follows = "systems";
        flake-parts.follows = "flake-parts";
        agent-skill-flake.follows = "agent-skills-nix";
      };
    };
  };

  outputs =
    {
      nixpkgs,
      flake-parts,
      agent-skills-nix,
      ...
    }@inputs:
    let
      # The skills this repo outputs: every skill under ./skills built into
      # per-skill packages plus the base install/preview apps.  The `name`
      # argument names the aggregate "all" bundle by owner + topic rather than
      # letting it default to the owner-wide `agent-skills-nhooey-all`.  That
      # owner-all is unresolvable — no single repo holds all of nhooey's skills
      # — and collides across every nhooey repo under agent-skills-nixpkgs / nur-packages'
      # last-write-wins `//` merge; the owner+topic name survives, mirroring
      # git-skills's `agent-skills-nhooey-git-all`.  The aggregate carries the
      # home-manager `isFlakeSkillsEnv` passthru itself, so `default` is
      # directly installable — no hand-rolled pack needed.
      base = agent-skills-nix.lib.mkAllSkillsFlake {
        inherit nixpkgs;
        source = import ./source.nix;
        skillsDir = ./skills;
        name = "agent-skills-nhooey-xtdb-all";
      };

    in
    flake-parts.lib.mkFlake { inherit inputs; } {
      systems = import inputs.systems;
      # Partition development-only outputs (`checks`, `devShells`, `formatter`)
      # into `./dev`, keeping `devshell`, `treefmt-nix`, and `document-skills`
      # out of the root `flake.lock` for downstream consumers.
      imports = [
        inputs.flake-parts.flakeModules.partitions
      ];

      partitionedAttrs = {
        checks = "dev";
        devShells = "dev";
        formatter = "dev";
      };

      partitions.dev = {
        extraInputsFlake = ./dev;
        module = {
          imports = [ ./dev/flake-module.nix ];
        };
      };

      # Expose the declarative reconcile one-liner (system -> shell snippet at
      # --scope=project) so downstream consumers can install this pack with
      # the same idiom the aggregate flakes use, instead of reaching into
      # apps.reconcile.program and appending the scope flag.
      flake.reconcileScript = base.reconcileScript;

      perSystem =
        { pkgs, system, ... }:
        let
          inherit (inputs) skill-authoring-skills;
          skill-citations = skill-authoring-skills.packages.${system}.skill-citations;

          # The repository's commands (tests, the eval and its node, the
          # release sweep, the drift report) as one Babashka tool. It acts
          # on the checkout holding the current directory, so the copy in
          # the store runs the working tree's evals and scripts.
          xtdb-skills = pkgs.writeShellApplication {
            name = "xtdb-skills";
            runtimeInputs = [
              pkgs.babashka
              pkgs.clojure
              pkgs.git
              skill-citations
            ];
            text = ''exec bb ${./scripts/xtdb-skills.clj} "$@"'';
          };
        in
        {
          packages = base.packages.${system} // {
            inherit xtdb-skills;
          };

          # `skill-citations` and `xtdb-skills` are apps as well as dev-shell
          # commands, so callers can run them at the versions this flake locks
          # without entering the shell.
          apps = base.apps.${system} // {
            inherit (skill-authoring-skills.apps.${system}) skill-citations;
            xtdb-skills = {
              type = "app";
              program = "${xtdb-skills}/bin/xtdb-skills";
              meta.description = "Run the xtdb-skills repository's commands";
            };
          };
        };
    };
}
