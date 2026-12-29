#!/usr/bin/env bash
set -euo pipefail

cd "${src}"

check-jsonschema --schemafile "${citenaSchemas}/config.schema.json" citena/citena.yaml
check-jsonschema --schemafile "${citenaSchemas}/sources.schema.json" citena/sources.yaml
check-jsonschema --schemafile "${citenaSchemas}/ir.schema.json" citena/ir.yaml
for ledger in citena/ledgers/*.yaml; do
	check-jsonschema --schemafile "${citenaSchemas}/ledger.schema.json" "${ledger}"
done

citena verify \
	--strict \
	--public-only \
	--target-release v2.2.0 \
	--full-audit \
	--format human

touch "${out}"
