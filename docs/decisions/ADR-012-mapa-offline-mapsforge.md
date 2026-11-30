# ADR-012 — Mapa offline no Shell com Mapsforge 0.25.0

**Estado:** aceito pelo arquiteto em 2026-11-30, com uma emenda ao ADR-003: o APK release passa de 148 KB para 496 KB. Isso continua pequeno para 2 GB de RAM, mas a RAM real será medida na central. As permissões de localização e de leitura do armazenamento ficam aprovadas, só para o mapa. Implementado e testado no emulador; **nada medido na central**. (Escrito como ADR-011 pelo agente e renumerado para 012, porque o 011 é a trilha Android 10.)

**Contexto.** `docs/308OS_FIRMWARE_ANDROID_RECENTE_CLAUDE_CODE.md` §3 e a proposta (PDF pág. 5) pedem "Mapa local + Carro" dentro do Shell: mapa ~2/3, telemetria ~1/3, mapas locais de Curitiba e região, sem internet. O ADR-003 pede app leve (sem AndroidX, sem WebView, sem código nativo).

**Decisão.** Renderizador **Mapsforge 0.25.0** (versão fixada em `android/app/build.gradle`): `mapsforge-map-android`, `mapsforge-themes` e, por transitividade, `mapsforge-map-reader`, `mapsforge-map`, `mapsforge-core` e `com.caverock:androidsvg:1.4`.

| Item | Resultado | Evidência |
|---|---|---|
| AndroidX | nenhum | `:app:dependencies --configuration evalDebugRuntimeClasspath`: só os 6 artefatos acima |
| Código nativo | nenhum (jars Java; módulo Gradle declara JVM 8) | `mapsforge-map-android-0.25.0.module` |
| API mínima | Java 8 bytecode, compatível com minSdk 25 | build e execução no AVD `os308_t3_71` (API 25) |
| APK `launcher` release (R8, `-Pnobrand`) | **148.575 B -> 496.520 B** (+347.945 B, +234%) | `assembleLauncherRelease` no commit anterior (`9c684fa`, via `git archive`) e neste |
| APK `launcher` debug (`-Pnobrand`) | 298.373 B -> 1.096.896 B (sem R8: inclui o dex inteiro das bibliotecas) | idem |
| Memória (AVD x86, PSS TOTAL, mapa Curitiba aberto) | ~37,8 MB (Native 8 MB, Dalvik 21 MB) | `dumpsys meminfo br.os308.shell`; **não vale para a central** (ARM, driver Mali) |

O mapa roda com o build minificado (R8) no AVD: o release assinado com a chave debug renderizou Curitiba normalmente.

**Justificativa do tamanho.** A faixa "40–80 KB" do ADR-003 já estava defasada (o Shell antes deste ADR tinha 148 KB em release / 298 KB em debug). O aumento é de ~340 KB em release e não cria dependência de ABI. O custo real não é o APK, é o runtime (renderização de tiles em CPU ARM, memória e I/O do `.map` de ~400 MB) e **precisa de medição na central**: primeira localização, fluidez e RAM (ver `docs/MAPAS_OFFLINE.md`). Se a medição reprovar, o plano B é desligar o mapa e manter o app de navegação externo (Apps), que o Shell já abre.

**Alternativas avaliadas (não implementadas).**
- *osmdroid*: voltado a tiles raster, offline via MBTiles/zip pré-renderizado (volumes muito maiores que o vetor do Mapsforge para a mesma região).
- *MapLibre Native*: vetor, porém com bibliotecas nativas por ABI (vários MB) e estilos/tiles próprios; contraria "sem código nativo".
- *WebView + Leaflet/MapLibre GL JS*: proibido pelo ADR-003.
- Renderizador próprio: custo de desenvolvimento desproporcional.

**Licenças e atribuição.**
- Mapsforge: **LGPL-3.0** (os POMs declaram "GNU Lesser GPL"; a versão 3 segue o upstream e foi informada na tarefa; não há arquivo de licença dentro dos jars). Código usado sem modificação, ligado estaticamente no APK. Para cumprir a LGPL ao redistribuir o APK/ROM: incluir o texto da licença e o aviso, manter o código-fonte do Mapsforge 0.25.0 acessível (é público, versão fixada) e permitir que o usuário reconstrua o app com outra versão da biblioteca (este repositório permite: o build é aberto). **Revisão jurídica não feita.**
- androidsvg 1.4: Apache-2.0 (POM).
- Dados de mapa: **© OpenStreetMap contributors**, licença **ODbL**. A atribuição está desenhada **sobre o mapa** (canto inferior esquerdo) em todo estado com mapa ou sem mapa. Os arquivos `.map` baixados de `download.mapsforge.org` herdam a ODbL.
- Assets do tema padrão (`mapsforge-themes`, ícones PNG/SVG): o POM declara LGPL; a licença de cada ícone **não foi verificada individualmente** (não verificado).

**Permissões novas (mudança de permissões: aprovação do arquiteto).**
- `ACCESS_FINE_LOCATION` (+ `ACCESS_COARSE_LOCATION`, exigida pelo lint junto com a fina): posição GPS, só com a tela Navegar aberta (`LocationManager`, `removeUpdates` ao sair). Concedida em tempo de execução (targetSdk 34 em API 25).
- `READ_EXTERNAL_STORAGE` (`maxSdkVersion 32`): ler `/sdcard/308os/maps/*.map` e `/storage/<volume>/308os/maps`. Sem ela o mapa ainda lê a pasta do app (`.../Android/data/<applicationId>/files/maps`), que não exige permissão. Como priv-app da ROM, a concessão pode ser pré-aprovada na imagem (decisão do arquiteto).

**Escopo.** Só mapa e posição. Busca de endereço, cálculo de rota, instruções e recálculo **não existem** (exigem índice e motor de rotas próprios; avaliar separadamente, ex.: GraphHopper/Valhalla sobre OSM). Selo "Offline" fixo; sem posição o mapa fica em Curitiba com aviso e sem marcador.

**Consequências.**
- A aba Navegar (`nav`) passa a ser `MapScreen`; a tela dividida anterior (mapa ilustrativo + mídia + carro) continua como `splitmedia` (botão em Apps de navegação).
- `MainActivity` ganhou `setChromeVisible` (tela cheia) e `onRequestPermissionsResult` (encaminha à `MapScreen`).
- Fix de GPS vindo de `emu geo fix` **não é rotulado SIMULADO** pelo Shell (o `LocationManager` não informa a origem); capturas do emulador não são evidência da central (regra 3).
- Tamanho dos `.map`: Paraná/Santa Catarina/Rio Grande do Sul vêm no arquivo **sul** (~387 MB); não há extrato só de Curitiba no servidor do Mapsforge.

**Revisitar quando:** a medição na central (CPU/RAM/fluidez) falhar, ou quando houver decisão sobre busca/rotas offline.
