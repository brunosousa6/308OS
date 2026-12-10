# Referências e rastreabilidade — 10/12/2026

## Fonte primária: 308OS (verificar commit antes de execução)

- Repo: https://github.com/brunosousa6/308OS
- HEAD de referência: `1d3c3bb7ddd8f164cfca25588b7a53cd1972bdfe`.
- ADR ativa proposta com bytes/fila/limites: https://github.com/brunosousa6/308OS/blob/main/docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md
- NWD serviço e callbacks: https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/NwdCanBinderLink.java
- NWD guard (não liberar tx5 genérico): https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/NwdTxGuard.java
- Engenharia reversa de UI/Trip: https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_CANSETTING_RE_2.md
- Campo Raise 21 quadros: https://github.com/brunosousa6/308OS/blob/main/docs/research/RAISE_TRIP_AB_C07_20261210.md
- PIDs suportados reais: https://github.com/brunosousa6/308OS/blob/main/docs/research/ECU_PIDS_REAIS_20261210.md
- Consumo e mistura E30 estimados: https://github.com/brunosousa6/308OS/blob/main/docs/research/CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md
- ROM 0.5 manifest: https://github.com/brunosousa6/308OS/blob/main/ENTREGA_ROM_05/manifest_release.json
- ROM 0.5 gates: https://github.com/brunosousa6/308OS/blob/main/ENTREGA_ROM_05/gates.json
- Cockpit V2 aprovado (cópia fiel incluída): https://github.com/brunosousa6/308OS/blob/main/docs/308OS_PROMPT_COCKPIT_V2_CLAUDE.md

## Referência pública adicional: pesquisa, não prova no nosso carro

- https://github.com/fdittgen-png/tankstellen/issues/1401 — debate e código experimental para tanque PSA, com `BSI 0x6FA / 21 51` e frame `0x0E6`. A publicação fala em plataformas PSA2/EMP2 e hardware STN/ELM mais capaz, **não fornece prova de compatibilidade com nosso T7 KWP2000**. Analisar critérios de suporte e técnicas de parser, NÃO reproduzir endereços/escala/queries sem rastreio do próprio carro.
- https://www.autoscaners.ru/data/launch/launch_coverage_tables/launch-peugeot-v42.61-coverage.pdf — documento de cobertura de diagnóstico PSA cita veículos/ECUs flex com função `Writing of alcohol content`. **É função de ESCRITA e não prova de parâmetro percentual de etanol legível no EC5**; não executar, usar apenas para pesquisar nome/família.
- https://www.e-iscan.com/public/i3esp/spec/PEUGEOT.html — lista comercial de diagnósticos inclui ME749 EC5 e sistemas com dados ao vivo; matriz de compatibilidade de outra marca/variante não prova disponibilidade do parâmetro desejado.
- https://autowp.github.io/ — catálogo de mensagens PSA CAN-INFO com trip computer em plataformas específicas; endereços e payloads são **referências históricas, não prova da nossa topologia Raise**.
- https://github.com/limbo666/openlauncher_custom — AIDL/rádio/volume NWD, aplicação do projeto para outra geração de centrais, adaptar criticamente.
- https://github.com/andreknieriem/open-headunit — referência de receptor de teclas NWD.
- https://github.com/ashafizullah/klikdash — exemplo de convivência launcher com NWD proprietária.
- https://github.com/nextlevelbuilder/ui-ux-pro-max-skill — guia de sistemas visuais (não stack Android Java).
- https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md — guia de hierarquia visual, não HTML como entrega.

## Regra de proveniência

Cada achado automotivo deve indicar `CONFIRMADO_EM_CAMPO`, `CONFIRMADO_NO_CODIGO`, `PROVAVEL`, `HIPOTESE` ou `SEM_EVIDENCIA` e citar arquivo/linha/hash ou URL de onde veio. Não misturar páginas genéricas 308 II (T9/EMP2) com nosso 308 T7/T71. Não afirmar que o CAN "tem tudo"; a Raise é um tradutor e pode omitir informações de BSI e ECU.
