# Agente D — ROM builder / QA (Sonnet / esforco alto)

Usar `rom/308os-7.1-0.8-integrado.json`, `rom/inject_plan.py`, `rom/inject.sh`, `rom/check_images.sh`, `rom/fsck_gate.sh`, `rom/ota/stage_08.py`. Criar gerador e verificadores para variante 0.9 sem alterar os originais. Patch binario de `system/bin/gocsdk_xr829` so permitido condicionalmente com hash base e nova allowlist exata, testes negativos e artefato validado pelo agente A. Preservar pacotes NWD essenciais, launcher fallback, boot/recovery. Preparar versoes `lab`, `compat` e (condicional) `native`. Nao fazer flash.
