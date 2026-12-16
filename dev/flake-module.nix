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
    { pkgs, system, ... }:
    let
      inherit (inputs) skill-authoring-skills;
      skill-citations = skill-authoring-skills.packages.${system}.skill-citations;
      xtdb-skills = self.packages.${system}.xtdb-skills;
    in
    {
      checks =
        skill-authoring-skills.lib.citationChecks {
          inherit pkgs;
          root = ../.;
        }
        // {
          # `bb test`: the eval's and release script's pure functions,
          # and the skills' names, none of which needs XTDB or Docker.
          unit-tests =
            pkgs.runCommand "xtdb-skills-unit-tests"
              {
                nativeBuildInputs = [ pkgs.babashka ];
                src = pkgs.lib.fileset.toSource {
                  root = ../.;
                  fileset = pkgs.lib.fileset.unions [
                    ../bb.edn
                    ../evals
                    ../scripts
                    ../skills
                    ../test
                  ];
                };
              }
              ''
                cd "$src"
                HOME="$TMPDIR" bb test
                touch "$out"
              '';
        };

      devshells.default = {
        name = "xtdb-skills";
        motd = "Entered the xtdb-skills dev shell. Run 'menu' to list commands.";

        # Babashka runs the repo scripts; the Clojure CLI runs the evals,
        # which talk to an XTDB node through the XTDB client.
        packages = [
          pkgs.babashka
          pkgs.clojure
        ];

        commands = [
          # ci
          {
            category = "ci";
            name = "check";
            help = "run nix flake check";
            command = "nix flake check";
          }

          # dev
          {
            category = "dev";
            name = "fmt";
            help = "format the repository with treefmt";
            command = "nix fmt";
          }
          {
            category = "dev";
            name = "xtdb-skills";
            help = "run the unit tests, the evals and their XTDB node, the release sweep or the drift report";
            package = xtdb-skills;
          }

          # maintenance
          {
            category = "maintenance";
            name = "update-flake";
            help = "update flake.lock";
            command = "nix flake update";
          }

          # skills
          {
            category = "skills";
            name = "skill-citations";
            help = "lock, verify or drift-check a skill's upstream citations";
            package = skill-citations;
          }
        ];
      };

      treefmt = {
        projectRootFile = "flake.nix";
        programs = {
          nixfmt.enable = true;
          shfmt.enable = true;
          yamlfmt.enable = true;
        };
        settings.formatter.markdown-sentence-per-line = {
          command = pkgs.lib.getExe inputs.document-skills.packages.${system}.markdown-sentence-per-line;
          includes = [ "*.md" ];
        };
      };
    };
}
