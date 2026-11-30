# Mapas offline do Shell (aba Navegar)

Decisão e licenças: `docs/decisions/ADR-012-mapa-offline-mapsforge.md`. Os arquivos de mapa **não** entram no Git nem no APK.

## O que funciona e o que não funciona (offline)

| Recurso | Estado |
|---|---|
| Mapa vetorial offline (Mapsforge 0.25.0, tema padrão) | funciona no emulador (Curitiba, `sul.map`); **não medido na central** |
| Posição por GPS (`LocationManager`, permissão em tempo de execução) | código pronto; no emulador usa `emu geo fix`; **não testado na central** |
| Sem posição: mapa em Curitiba + aviso, sem marcador | funciona (testes JVM + emulador) |
| Coluna Carro (consumo médio, velocidade, autonomia) | seleção de fonte por métrica (`BoardModel`), origem em cada cartão |
| Tela cheia, zoom, centralizar, escolher região | funciona no emulador |
| Busca de endereço, rota, instruções, recálculo | **não implementado** (exigem índice e motor de rotas próprios) |

## Onde baixar

Servidor oficial do Mapsforge (mapas já no formato `.map`, versão 5): `https://download.mapsforge.org/maps/v5/south-america/brazil/`

| Arquivo | Tamanho (listagem de 2026-10) | Cobre |
|---|---|---|
| `sul.map` | 387 MB (406.282.971 B no download de teste) | PR, SC e RS (Curitiba incluída) |
| `sudeste.map` | 768 MB | SP, RJ, MG, ES |
| `centro-oeste.map` | 234 MB | GO, MT, MS, DF |
| `nordeste.map` | 442 MB | região Nordeste |
| `norte.map` | 284 MB | região Norte |

Para Curitiba e arredores use `sul.map`. Não há extrato menor só do Paraná nesse servidor; um extrato próprio exige o `mapsforge-map-writer` (Osmosis) sobre dados OSM e não faz parte desta entrega. Confira o hash do arquivo após baixar (o teste usou SHA-256 `66847d974ae233431823313beb673c3aa5f56e866698ba8fa06bd744f34cb1f9`; o servidor republica as regiões periodicamente, então o hash muda).

## Onde copiar (importação por região)

O Shell varre estas pastas ao abrir a aba e em "Procurar mapas":

1. `/sdcard/308os/maps/` (precisa da permissão de armazenamento concedida);
2. `/sdcard/Android/data/<applicationId>/files/maps/` (sem permissão; `br.os308.shell` no launcher, `br.os308.shell.eval` no eval);
3. `/storage/<volume>/308os/maps/` (pendrive/SD).

Cada `.map` é uma região. O Shell lê os limites do cabeçalho e carrega o menor arquivo que cobre a posição (ou Curitiba, sem GPS). O botão **Mapas** lista as regiões instaladas, deixa escolher uma (a escolha fica salva) ou voltar ao modo Automático. Arquivo inválido é ignorado e listado na mensagem.

No emulador (só ele; nunca na central nesta fase):

```
adb -s emulator-5676 shell mkdir -p /sdcard/308os/maps
adb -s emulator-5676 push sul.map /sdcard/308os/maps/sul.map
adb -s emulator-5676 shell pm grant br.os308.shell android.permission.ACCESS_FINE_LOCATION
adb -s emulator-5676 shell pm grant br.os308.shell android.permission.READ_EXTERNAL_STORAGE
adb -s emulator-5676 emu geo fix -49.2733 -25.4284      # longitude, latitude (Curitiba)
```

## Atribuição

"© OpenStreetMap contributors" (ODbL) está desenhada sobre o mapa e deve permanecer visível. Dados do OpenStreetMap: https://www.openstreetmap.org/copyright

## Medições pendentes na central (bancada, sem ADR-010 de gravação)

Primeira localização (frio/quente), fluidez do pan/zoom com o mapa aberto, RAM (`dumpsys meminfo`), carga de CPU do serviço de GPS (a proposta cita ~2 núcleos) e leitura do `.map` em USB vs. armazenamento interno. Os números do emulador (x86, GPU por software) não valem como evidência da central.
