# Padrao de evidencias e 'prova'

Cada teste tem `test_id`, `branch_sha`, `apk_SHA`, `rom_SHA`, `hardware_fingerprint`, `date`, `mode = UNIT|SIMULATED|FIELD`, `expected`, `observed`, `result`, `attachment` e `operator`. Prova de um evento físico requer log do carro/filmagem ou anotacao especifica; tests synthetic nunca entram como FIELD.

A pasta de release contem: `reports/CI.json`, `reports/rom_diff.json`, `reports/firmware_patch.json`, `reports/blackbox_sample.zip`, `reports/wheel_capture.jsonl`, `reports/consumption_windows.csv`, `reports/field_results.csv`, `reports/screenshots/`, `MANIFEST_RELEASE_1_0_0.json`. Artefatos binarios privados ficam em armazenamento do usuario/USB, nao Git.

Critico: source original SHA, patch SHA, SHA do binario lido da imagem, SHA da imagem e ZIPs nao substituiveis por descricao no MD. `PROVEN` significa check de codigo/binario; `FIELD_OK` deve ser ligado a resultado fisico.
