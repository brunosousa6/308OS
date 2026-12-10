# C11 — Mapa offline: importação segura (2026-12-10)

Foto de 10/12: "Mapa offline não instalado". **Não é falha do app**: nenhum arquivo `.map` foi copiado para a central. O mapa **não** vai dentro do `system.img` da ROM 0.5 (a partição tem 2 GiB e o arquivo do Brasil/região tem centenas de MB; inflar a `/system` aumenta risco de build e de OTA sem ganho).

## Onde o app procura (confirmado no código: `MapScreen` + `MapRegions.scan`)

1. `/sdcard/308os/maps/` (armazenamento interno)
2. pasta do app: `Android/data/br.os308.shell/files/<APP_SUBDIR>/`
3. qualquer USB/SD montado: `/storage/<volume>/308os/maps/` (exceto `emulated`/`self`)

Aceita arquivos `*.map` do **Mapsforge** (extensão sem diferenciar maiúsculas, tamanho > 0). Com vários, escolhe a região que cobre a posição (limites lidos do cabeçalho do `.map`).

## Procedimento (com o carro parado)

1. No PC: baixar o `.map` da região (Mapsforge, ex. `south-america/brazil` ou recorte estadual) de um espelho oficial e conferir o SHA-256 publicado; respeitar a licença (dados OpenStreetMap, ODbL — atribuição).
2. Copiar para um pendrive na pasta `308os/maps/`.
3. Plugar o pendrive na central e abrir a tela **Mapa**: a região deve aparecer. Para uso permanente, copiar o arquivo para `/sdcard/308os/maps/` pelo gerenciador de arquivos da central.
4. Sem arquivo: a tela continua mostrando a instrução (visto na foto de 10/12). A varredura ignora arquivos vazios ou de outra extensão (`MapLogicTest.scanFindsOnlyNonEmptyMapFiles`); a instrução em si não tem teste automático.

## Fora de escopo

- Nenhum download automático e nenhuma cópia pela ROM/OTA.
- Navegação curva-a-curva: não faz parte da ROM 0.5.
