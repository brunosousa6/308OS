# ADR-015 — Android Auto próprio a partir do Open Headunit (A → B)

**Data:** 2026-12-04 · **Status:** proposto · **Relaciona:** ADR-003, ADR-004, ADR-013 · **Pesquisa:** `docs/research/OPEN_HEADUNIT_ARCH.md`, `docs/research/ANDROID_AUTO_OPEN_SOURCE.md`

## Contexto
O Android Auto hoje depende do HUR (`gb.xxy.hr`), aberto por intent de launcher sem estado nem vídeo na janela do Shell. O usuário decidiu que o Android Auto
deve evoluir para solução própria aproveitando o **Open Headunit** (OHU, AGPL-3.0, `com.andrerinas.headunitrevived`, commit `388a2a2f293b`), com uso pessoal.
Restrições mantidas: fase offline, nenhum mexer em certificados/autenticação/restrições de segurança do Android Auto, simulado nunca é real, Shell sem AndroidX (ADR-003).

## Decisão (proposta)
1. **Etapa A — APK separado, só para provar compatibilidade.** O Shell usa apenas a API de automação pública do OHU (`OpenHeadunitProjection`): detectar, `ACTION_CONNECT`
   (USB), `ACTION_DISCONNECT`, estado por `SESSION_STATE`, `ACTION_SET_NIGHT_MODE`, `ACTION_RAISE_PROJECTION`, sondagem `ACTION_QUERY_STATE`. O que a API não tem
   (início automático, retorno ao 308 OS, Wi-Fi) fica **indisponível**; o Shell não escreve nas configurações do OHU nem liga "Allow external configuration".
2. **Prioridade do hub sem escolha gravada:** Open Headunit (se instalado e com AutomationReceiver) → HUR (fallback, comportamento inalterado) → indisponível. Escolha explícita do usuário prevalece.
3. **HUR continua fallback** até a validação física abaixo passar; só então a Etapa B é aberta.
4. **Etapa B — incorporar o motor como módulo Gradle** (`:ohu-engine`, recortado: sem Nearby/Wi-Fi/CarPlay/second-screen), preferencialmente em **processo separado** (`:projection`),
   vídeo em **SurfaceView** (validar na Mali-400). Exige decisão do arquiteto sobre AndroidX no APK e sobre a licença (abaixo). Não começa antes da Etapa A validada.

## Licença AGPL-3.0 — obrigações (não é parecer jurídico)
- **Uso pessoal sem distribuição:** nenhuma obrigação de publicar [provável]. Manter os avisos e o `COPYRIGHT_MICHAEL_REID_GPLv3AFFERO.txt` junto a qualquer cópia do código.
- **Se houver distribuição** (APK, imagem de ROM ou cópia a terceiros), de qualquer das etapas: oferecer o **código-fonte correspondente completo** (§6) da versão distribuída, manter licença e avisos, e
  informar as modificações (§5a). Backups/APKs continuam fora do Git e de serviços externos.
- **Etapa A (APK separado, comunicação por intents):** programas distintos; o 308 OS não incorpora código do OHU [provável, questão jurídica não verificada].
- **Etapa B (código do OHU dentro do APK do 308 OS):** o APK combinado passa a ser obra sujeita à AGPL-3.0 (§5c), **inclusive o código do Shell**; processo separado não altera isso.
  Distribuir o 308 OS nessa forma = publicar o código do Shell sob AGPL. Decisão consciente exigida antes de iniciar.
- §13 (interação remota pela rede) pode se aplicar ao modo Wi-Fi/servidor do OHU se houver versão modificada [não verificado]; a fase USB não o aciona.
- Terceiros: `play-services-nearby` é proprietário (remover na Etapa B); licença do FFmpeg pré-compilado [não verificado] precisa ser conferida antes de redistribuir.

## Critérios de validação física (Etapa A, USB primeiro; nada abaixo foi verificado)
1. **USB:** telefone entra em AOA pelo cabo na porta da central; `SESSION_STATE` chega a `projecting`; `QUERY_STATE` responde `connected`.
2. **Vídeo H.264 por hardware** (MediaCodec do T3, sem cair em FFmpeg), 1024×600, sem travas de exibição; registrar TEXTURE × SURFACE.
3. **Áudio:** mídia, navegação e assistente saem nos alto-falantes; foco de áudio correto com rádio/BT/NWD; sem corte com chamada.
4. **Microfone:** captura (`RECORD_AUDIO` concedido ao OHU) e comando de voz funcionando.
5. **Toque:** latência e multitoque aceitáveis na tela de 1024×600.
6. **PSS/memória:** medir `dumpsys meminfo` do OHU e do Shell juntos; sem matar processos nem swap excessivo em 2 GB.
7. **Reconexão:** desconectar/reconectar o cabo e reiniciar o OHU volta à projeção; `connect` sem telefone expira em 20 s sem travar a UI.
8. **Prioridade de ré e de chamadas:** câmera de ré e chamada BT da NWD têm precedência sobre a projeção e a devolvem ao terminar.
9. **Retorno à Home:** sair da projeção volta ao Shell (ADR-013); botão "Voltar à projeção" (`RAISE_PROJECTION`) retorna.
10. **Sessão mantida ao trocar de tela:** a sessão continua no serviço do OHU quando o Shell vai à frente; sem rebuild lento do decoder ao voltar.
Falhar em 1, 2, 3 ou 8 mantém o HUR como padrão.

## Consequências
- Positivas: estado real da sessão no Shell, sem reimplementar o protocolo; HUR preservado como fallback; nenhuma permissão nova no Shell.
- Negativas: dois apps de terceiros no carro durante a Etapa A; dependência de versão do OHU ≥ a que traz o AutomationReceiver (wiki: v3.4.0) [não verificado]; modo noturno do OHU é gravado na configuração dele.

## Revisitar quando
Resultado da validação física; decisão do arquiteto sobre AndroidX/AGPL na Etapa B; mudança na API de automação do OHU (novos comandos de início automático/retorno).
