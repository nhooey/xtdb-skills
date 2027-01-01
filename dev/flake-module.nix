{
  inputs,
  self,
  ...
}:
{
  imports = [
    inputs.devshell.flakeModule
    inputs.treefmt-nix.flakeModule
  ];

  perSystem =
    {
      inputs',
      lib,
      pkgs,
      system,
      ...
    }:
    let
      allSkills = self.packages.${system}.agent-skills-nhooey-xtdb-all;
      citena = inputs'.citena.packages.default;
      citenaSchemas = inputs'.citena.packages.schemas;

      citenaSrc = lib.fileset.toSource {
        root = ../.;
        fileset = ../citena;
      };

      unitTestsSrc = lib.fileset.toSource {
        root = ../.;
        fileset = lib.fileset.unions [
          ../bb.edn
          ../citena
          ../evals
          ../scripts
          ../skills
          ../test
        ];
      };

      # Repository command runner packaged as an app (`nix run .#xtdb-skills --`).
      # Kept out of `devShells.default` so `nix develop` stays instant across edits.
      xtdbSkillsApp = pkgs.writeShellApplication {
        name = "xtdb-skills";
        runtimeInputs = [
          citena
          pkgs.babashka
          pkgs.clojure
          pkgs.git
        ];
        text = ''exec bb ${../scripts/xtdb_skills.clj} "$@"'';
      };
    in
    {
      apps = {
        citena = {
          type = "app";
          program = lib.getExe citena;
          meta.description = "Verify, inspect, pin, and drift-check citena citation catalogs";
        };
        xtdb-skills = {
          type = "app";
          program = lib.getExe xtdbSkillsApp;
          meta.description = "Run the xtdb-skills repository's commands";
        };
      };

      checks = removeAttrs self.packages.${system} [ "default" ] // {
        # Offline Draft 2020-12 schema validation and full 4-state drift,
        # policy, privacy, and release-range observation ledger audit.
        citena-catalog = pkgs.runCommand "xtdb-skills-citena-catalog" {
          inherit citenaSchemas;
          src = citenaSrc;
          nativeBuildInputs = [
            citena
            pkgs.check-jsonschema
          ];
        } (builtins.readFile ../scripts/check-citena-catalog.sh);

        skill-budget = inputs.agent-skills-nix.lib.mkBudgetCheck {
          inherit pkgs;
          skills = [ allSkills ];
        };

        skill-lock = inputs.agent-skills-nix.lib.mkSkillLockCheck {
          inherit pkgs;
          lockFile = ../flake.lock;
        };

        skill-public-leak = inputs.agent-skills-nix.lib.mkPublicLeakCheck {
          inherit pkgs;
          paths = [
            ../AGENTS.md
            ../README.md
            ../citena
            ../evals
            ../scripts
            ../skills
            ../test
          ];
        };

        skill-shipped-links = inputs.agent-skills-nix.lib.mkShippedLinksCheck {
          inherit pkgs;
          skills = allSkills;
        };

        skills-manifest-schema = inputs.agent-skills-nix.lib.mkSkillsManifestCheck {
          inherit pkgs;
          manifestFile = ../.agents/skills.yaml;
        };

        # `bb test`: pure eval helpers, release-tag ordering, `xtdb-skills`
        # CLI plans, skill layout, and footnote-to-citena catalog parity.
        unit-tests =
          pkgs.runCommand "xtdb-skills-unit-tests"
            {
              nativeBuildInputs = [ pkgs.babashka ];
              src = unitTestsSrc;
            }
            ''
              cd "$src"
              HOME="$TMPDIR" bb test
              touch "$out"
            '';
      };

      devshells.default = {
        devshell = {
          name = "xtdb-skills";
          motd = ''
            {bold}{14}Entering xtdb-skills dev shell{reset}
            Run {bold}menu{reset} to list available commands.
          '';
        };

        env = [
          {
            name = "CITENA_SCHEMAS";
            value = "${citenaSchemas}";
          }
        ];

        # Babashka runs repo scripts, Clojure runs evals against XTDB, and
        # `citena` + `check-jsonschema` verify the citation and ledger catalog.
        packages = [
          citena
          pkgs.babashka
          pkgs.check-jsonschema
          pkgs.clojure
        ];

        commands = [
          # ci
          {
            category = "ci";
            name = "check";
            help = "Run all flake checks";
            command = "nix flake check";
          }
          {
            category = "ci";
            name = "verify-citations";
            help = "Run offline citena verification across citations and observation ledgers";
            command = ''exec citena verify --strict --public-only --target-release v2.2.0 --full-audit "$@"'';
          }

          # dev
          {
            category = "dev";
            name = "fmt";
            help = "Format repository files with treefmt";
            command = "nix fmt";
          }
          {
            category = "dev";
            name = "xtdb-skills";
            help = "Run unit tests, evals and their XTDB node, release sweeps, ledger sync, or drift checks";
            command = ''exec bb "$PRJ_ROOT/scripts/xtdb_skills.clj" "$@"'';
          }

          # maintenance
          {
            category = "maintenance";
            name = "update-flake";
            help = "Update root and dev flake lockfiles";
            command = "nix flake update && nix flake update --flake ./dev";
          }
        ];
      };

      treefmt = {
        projectRootFile = "flake.nix";
        settings = {
          global.excludes = [
            "citena/snapshots/**"
          ];
          formatter.markdown-sentence-per-line = {
            command = lib.getExe inputs.document-skills.packages.${system}.markdown-sentence-per-line;
            includes = [ "*.md" ];
          };
        };
        programs = {
          nixfmt.enable = true;
          shfmt.enable = true;
          yamlfmt.enable = true;
        };
      };
    };
}
