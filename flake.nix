{
  description = "xtdb-skills: XTDB 2.x agent skills for XTQL queries, XTDB 1-to-2 migration, embedded Clojure nodes, history, write path, and storage garbage collection";

  inputs = {
    # Track nixos-unstable for current skill tooling and Nix packages.
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

    flake-parts = {
      url = "github:hercules-ci/flake-parts";
      inputs.nixpkgs-lib.follows = "nixpkgs";
    };

    systems.url = "github:nix-systems/default";

    # `agent-skills-nix` is the builder library, not a skill — it turns skill
    # directories into installable derivations and aggregates them.
    agent-skills-nix = {
      url = "github:nhooey/agent-skills-nix";
      inputs = {
        flake-parts.follows = "flake-parts";
        nixpkgs.follows = "nixpkgs";
        systems.follows = "systems";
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
      # Rich Nix package descriptions kept out of startup SKILL.md frontmatter
      # so autocomplete triggers stay compact while `nix search` metadata stays
      # descriptive.
      skillDescriptions = {
        xtdb-clojure = "Write, read, and debug XTQL queries for XTDB 2.x; migrate XTDB 1 and early 2.x beta Datalog, APIs, and transaction ops (including conditional ASSERT writes); and run embedded, in-process XTDB 2.x nodes and uberjars from Clojure.";
        xtdb-storage-growth = "Diagnose XTDB 2.x storage growth across history versions (put, patch, delete, erase, and :system-time), volatile-field table splits, write-path blocks and level-0 tries, storage garbage collection, caches, detached databases, and logs.";
      };

      # Every skill under ./skills built into per-skill packages plus the
      # owner+topic aggregate `agent-skills-nhooey-xtdb-all` (also `default`).
      base = agent-skills-nix.lib.mkAllSkillsFlake {
        inherit nixpkgs;
        source = import ./source.nix;
        skillsDir = ./skills;
        descriptions = skillDescriptions;
        name = "agent-skills-nhooey-xtdb-all";
      };
    in
    flake-parts.lib.mkFlake { inherit inputs; } {
      systems = agent-skills-nix.lib.defaultSystems;

      # Partition development-only outputs (`apps`, `checks`, `devShells`,
      # `formatter`) into `./dev`, keeping `citena`, `devshell`, `treefmt-nix`,
      # and `document-skills` out of the root `flake.lock` for downstream
      # consumers.
      imports = [
        inputs.flake-parts.flakeModules.partitions
      ];

      partitionedAttrs = {
        apps = "dev";
        checks = "dev";
        devShells = "dev";
        formatter = "dev";
      };

      partitions.dev = {
        extraInputsFlake = ./dev;
        module = {
          imports = [
            ./dev/flake-module.nix
            inputs.agent-skills-nix.flakeModules.skillChecks
          ];
        };
      };

      perSystem =
        { system, ... }:
        {
          packages = base.packages.${system};
        };
    };
}
