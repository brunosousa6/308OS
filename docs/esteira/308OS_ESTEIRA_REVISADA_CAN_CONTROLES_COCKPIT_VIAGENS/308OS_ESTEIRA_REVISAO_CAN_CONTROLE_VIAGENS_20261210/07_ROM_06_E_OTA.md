# Frente ROM-06 — uma ROM nova de verdade, sem sobrescrever a 0.5

## 1. Política de versões

- **Firmware instalado no carro:** 0.4-minimo vc33; conservar como referência operacional.
- **ROM 0.5 candidata:** offline concluída `system_308os-7.1-0.5-integrado.img`, hash `95571a49...bae1c`; preserve seus artefatos e relatórios. **Não repetir build com o mesmo nome** ou reescrever manifestos.
- **Nova versão deste ciclo:** `ROM 0.6 / launcher vc36+`, com **Cockpit V2 e integração Raise ativa estreita** incorporados ao `system.img`; se as funções de tanque/etanol ainda não comprovadas, o sistema deve exibir honestamente `SEM FONTE`, não bloquear entrega da UI e da consulta Trip.

## 2. Construção em modo de esteira

1. Reconciliar Git SHA, subárvore limpa, backups originais, ROM 0.4/0.5 e APKs. **Congelar o hash do APK vc36 compilado**, assinatura idêntica à vc33/vc35 instalada. Não gerar versão com mesma `versionCode` da 0.5.
2. Criar `rom/308os-7.1-0.6-integrado.json` em cópia de receita nova; usar `rom/308os-7.1-0.5-integrado.json` **como padrão de estrutura**, mas **originar o build na imagem original NWD**, não modificar a 0.5 em cima (evitar camadas difusas).
3. Adaptar `rom/build_05.sh`, `rom/make_recipe_05.py`, `rom/ota/stage_05.py` para `06` com mudanças mínimas e testes novos, sem quebrar a esteira congelada 0.5. Se possível parametrizar para versões **sem alterar comportamento da 0.5**; explicar risco de regressão.
4. Injetar APK vc36 como app de sistema, preset visual V2 e artefatos estritamente necessários. Não substituir `com.nwd.can.setting` de `carconfig`, não promover Shell para `sharedUserId=android.uid.system`, não trocar Android kernel, recovery, GOC, MCU, áudio, rádio, ré nem `:aaengine`.
5. Preservar a flag `TripQuery` como **piloto sob controle do usuário** até ensaio físico; código completo pode estar incorporado à ROM, mas não enviar TX espontâneo durante boot ou movimento.
6. Testar offline **diferença arquivo a arquivo SHA-256**, allowlist estrita de alterações em `/system`, `e2fsck`, boot property exata, assinatura APK (`apksigner`), `versionCode` >35, `minSdk=25`, armeabi-v7a, HOME; controle negativo mutando 1 byte não permitido deve reprovar.
7. Gerar `system_308os-7.1-0.6-integrado.img`, `1_TESTE_nao_grava_0.6.zip`, `2_INSTALAR_rom_0.6.zip`, `3_RESTAURAR_original.zip`, `manifest_release.json`, `SHA256SUMS.txt`, `gates_06.json`. Assinatura OTA aceita pela recovery conhecida, verificar hash pós-cópia, zip legível, caminho `/usbhost` correto, sem falha de aritmética 32-bit BusyBox. Nunca embutir `system.img` num pacote desnecessariamente grande se a recuperação NWD requer imagem externa.
8. Colocar artefatos de construção e chaves fora do Git, em subpasta nova, por exemplo `firmware/builds/308os-7.1-0.6-integrado/` e `firmware/builds/usb_ROM_06/`; commitar só scripts, docs, hashes e manifestos sem segredo.

## 3. O que um teste offline prova — e não prova

**Prova:** integridade ext4, patch controlado, APK consistente, assinatura do pacote, teste de respostas com fixtures, screenshot UI em AVD.

**Não prova:** comunicação ativa com Raise, resposta do tank/etanol, AAC/AA som real, controle de volume PT2313, rádio, ré, estabilidade com ACC, nem boot da nova ROM na placa específica. A ROM 0.4 foi instalada, mas *a 0.6 não está homologada*.

## 4. Barreira para flash que permanece (não é excesso de conservadorismo no CAN)

`ENTREGA_ROM_05/gates.json`: G13 USB ainda pede verificação pós-reinserção; G14 recuperação com Android que não inicia ainda bloqueada. Avançamos na engenharia do CAN e da nova ROM **sem ficar refazendo o firmware do carro**. Só autorizar instalação física quando backup original em outra mídia, acesso/recovery comprovado, arquivo USB verificado e decisão presencial do proprietário forem registrados. A geração da 0.6 deve seguir mesmo com gate de flash fechado.

## 5. Matriz de compatibilidade obrigatória

| Componente | Regressão a comprovar |
|---|---|
| HOME | 308 OS abre após boot frio e após ACC |
| NWD GOC / OBD | ELM novo continua estável, sem dois donos OBD |
| Radio FM e áudio | fonte, volume, mute, AA e chamadas sem regressão |
| Raise Info Car | consulta manual só sob flag; RX e credibilidade de dados |
| Câmera de ré / volante | prioridade original, sem escrita inesperada |
| Trip DB | 29 viagens/198,9 km observadas anteriormente preservadas; schema imutável salvo migração explícita |
| Mapas | ausência de mapa deve exibir pendência, não travar |
| UI | Cockpit V2 + Clássico, AVD 1024×600 e reais no campo |

**Entregável de release:** somente uma nova versão que passou offline + passou visual + tem `NAO_TESTADO_CAMPO` explícito onde for verdade. Nunca incluir um `2_INSTALAR` com nome confundível com o da 0.5.
