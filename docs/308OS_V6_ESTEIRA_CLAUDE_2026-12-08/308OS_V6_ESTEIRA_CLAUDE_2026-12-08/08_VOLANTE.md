# V1 | Comandos de volante: da captura passiva à ação confiável

## Diagnóstico exato

- `keys/KeyEventReceiver.java` recebe broadcast `com.nwd.action.ACTION_KEY_VALUE`, lê extras `extra_key_value` e `extra_key_type` e registra eventos.
- `KeyEventAdapter.java` classifica FIRST/REPEAT/DUPLICATE por identidade e tempo (`DUP_MS=20`, `REPEAT_GAP_MS=350`, `LONG_MS=600`), mas a semântica real de `extra_key_type` não foi confirmada.
- `KeyEventLog.java`: anel de 64 registros, limite de 20/s, contagem de descartes.
- `KeyEventExport.java`: JSONL com origem FIELD/SYNTHETIC/REPLAY/UNKNOWN; estado padrão não prova campo.
- `MediaCommandRouter.java` possui destinos AA, RADIO, BLUETOOTH, SESSION, ACTIVE; evita fallback errado para outra fonte.
- **Em produção o mapa é `SteeringKeyMap.disabled()`**. Nada é encaminhado pelo mecanismo próprio. Qualquer relato “volante integrado ao 308OS” está adiantado.
- IDs PSA-RE de ângulo do volante NÃO são códigos multimídia. NWD pode executar ação nativa antes de o Shell receber evento: risco de “pular 2 faixas”.

## Solução proposta

### Passo offline 1: confiabilidade do observador
- Garantir registro idempotente e seguro para Android 7.1; sem `BadParcelableException` derrubando UI (teste de segurança existente).
- Melhorar diagnóstico JSONL com versão app, relógio monotônico e parede (sem mistura), pacote/rota da fonte ativa, valor/tipo original, fase inferida, contadores de descartes e efeito NWD anotado manualmente.
- Exportações sintéticas SEMPRE `simulated=true`; FIELD somente por captura real declarada. Redigir PII.
- Garantir que nenhum export captura dados sensíveis extras sem limite; mascarar string desconhecida e preservar apenas chaves em allowlist.
- Mapear roteador por fonte atual e validar `NO_SINK`/`REFUSED` visível; nunca reencaminhar para uma fonte diferente.
- **Mapa de produção continua vazio**. Testes sintéticos podem usar `.validated()` dentro de fixture, nunca editar `disabled()` para adivinhar.
- Não criar receiver com permissão global nem substituir o controle de volante nativo.

### Passo físico 2: matriz de reconhecimento (carro parado, com autorização de observação)

Para **cada tecla**: pelo menos 5 toques curtos isolados, 3 pressões longas, duas sequências rápidas e 1 teste em cada fonte relevante (FM, BT NWD, AA). Registrar:
- código original, **tipo** Java (`Byte`, `Integer` etc.), `extra_key_type`, intervalo entre eventos, FIRST/REPEAT/DUPLICATE inferidos;
- efeito visível/audível executado pela NWD **sem o Shell agir**;
- se o Shell recebe broadcast dinâmico enquanto em primeiro plano, segundo plano, AA fullscreen e câmera de ré;
- se há mídia duplicada/nativa antes de habilitar qualquer roteamento.

Sem captura completa ou se `extra_key_type` oscilar: estado NÃO VALIDADO; somente log.

### Passo offline 3: ativação por allowlist
- Após capturas, criar tabela **explícita** `(code, type, origem, fonte, ação, regra de repetição, supressão de duplicação)` com evidência de campo e revisão independente.
- Se NWD já executa a ação, **não reenviar**. Para fonte em que não executa, encaminhar apenas com evidência positiva de necessidade.
- `MediaSession.Callback.onMediaButtonEvent()` pode ser considerado como caminho adicional do Android para eventos padrão. NÃO ativar dois caminhos simultâneos sem correlação por origem/seq, para evitar duplicação NWD + Android + Shell.
- Limiar de `20/350/600 ms` é hipótese implementada, não valor validado; reajustar somente a partir de histograma real.
- Suportar comportamento distinto por fonte e por contexto de chamada/AA/ré. Ignorar comando desconhecido.
- Não usar comandos CAN TX para mapear botão; mapeamento deve vir de eventos já emitidos pela NWD.

## Casos de teste necessários
1. Dois toques legítimos separados por >20ms não são perdidos.
2. Entrega duplicada da mesma ação dentro de 20ms é suprimida se mesma identidade e contexto.
3. Long press em sequência repetida dispara no máximo a ação configurada; não pressupor que NWD emita DOWN/UP.
4. Fonte muda no meio de uma pressão: mapear regra clara para aplicar em ACTIVE no instante correto, sem agir na fonte anterior.
5. Mesmo código em tipos diferentes: só aceitar par validado.
6. Quando rádio NWD já mudou estação: Shell não manda segundo NEXT.
7. Durante chamada: media sink pode recusar; comando de atender/desligar não se habilita por inferência.
8. Sem captura: `SteeringKeyMap.disabled().enabled()==false`, zero roteamentos.
9. Export replay/fake não se transforma em origem FIELD nem em allowlist de produção.
10. Receiver ausente/revogado: informar diagnóstico, não falhar Home.

## Resultado esperado
- Entregável offline: capturador e gerador da **proposta de mapping**, tests, template `V6_VOLANTE_CAPTURA.csv`.
- Após campo: `V6_VOLANTE_MAPA_VALIDADO.md` com link a evidência privada e hash; só então propor mudança do `SteeringKeyMap`/fonte.
- Se não houver campo: avanço técnico parcial correto, **não declarar botões operacionais**.

## Fontes
- `docs/research/P2_14_PAINEL_VOLANTE.md` e `docs/decisions/ADR-006-nwd-can-leitura-por-callback.md`.
- https://developer.android.com/reference/android/media/session/MediaSession.Callback
- https://github.com/prototux/PSA-RE (ângulo do volante não é código de botão NWD)
