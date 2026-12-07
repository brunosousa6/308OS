# A5 — Android Auto, suspensão e áudio

**Tipo/modelo/esforço:** android-developer / sonnet / medium. **Onda:** 2. **Tarefas:** P2-11/12/13. Skills: Android legacy, depuração/regressão/verificação expostas, token-efficiency/orchestration. Referência externa: Open Headunit e documentação Android, somente nos caminhos necessários.

## Arquivos

`projection/` nos trechos afetados; `media/CallStateHub.java`, `NwdEqReference.java`, `NwdEqBaseline*`, `NwdMediaControl.java`, `NwdMediaOutcome.java`; trechos necessários de `:aaengine` e, apenas se preciso, `:audiodsp`. Esta ampliação ao módulo do motor é explícita. Não assumir toda `media/`. `CallGuard`/`CallMonitor` são A2; volante é A6; MainActivity/Prefs/AIDL/PrepareUpdate ficam com o principal.

## Contrato antes do patch

Ré/chamada suspendem apresentação e continuam processando o protocolo USB/TLS. **Preparação de atualização é diferente:** encerra/libera recursos, conclui as gravações pendentes da viagem e impede novas escritas e bloqueia reconexão até a política de retomada. Coordenar isso com A4. Minimizado conserva som e não intercepta imagem/toque da Home; não destruir Surface interna necessária só por estar minimizado.

## Casos e aceite

1. Sink PCM falso recebe blocos novos durante suspensão. A pausa pontual atual não basta como garantia: aplicar política persistente na saída, lidar com cauda enfileirada e retorno sem despejo. Testar razão definida antes de TransportStarted. Preservar consumo/ACK do protocolo quando a sessão deve continuar.
2. Ré ativa, fim de sessão zera máscara, nova sessão no mesmo Binder: todas as razões desejadas precisam ser reaplicadas. Testar liberações em ambas as ordens; não fazer RPC a cada tick como solução.
3. ACTIVE velho reentregue, novo ACTIVE de mesmo enum, UNKNOWN: consumidor precisa receber renovação relevante. Manter distinção fresco/velho; não aumentar indiscriminadamente a janela curta para 600 s.
4. Callback de vínculo A enfileirado, B ativo, callback antigo chega: geração antiga não altera a atual. Intenção local de chamada/ré bloqueia antes de confirmação remota.
5. Modos atual/próxima conexão continuam distintos. Minimizado/dividido/invertido/cheio não devem recriar sessão USB apenas por apresentação. Não prometer efeito físico sem o teste da visita.
6. Save inicial da referência EQ falha: preservar snapshot original e repetir persistência, sem recapturar ajuste já modificado. Primeiro ajuste não pode ser enviado se a garantia de recuperação prometida não existe. Restauração não apaga referência por contagem de envios; readback ausente/divergente conserva evidência.
7. Mapear EQ nativo/DSP PCM/efeitos/ganho/volume por fonte e quem escreve. Bypass é efetivo; envio, Settings e som são provas diferentes. Preparar A/B dentro da mesma fonte, trecho e volume.

Transforme os quatro resultados do harness em regressões e acrescente os casos PCM/geração ainda não executados. Relógios e motores do harness são controlados; não chamar isso de teste Android/USB real.

## Entrega

Diff, testes dirigidos de app/motor e contrato com A2/A4; roteiro físico do áudio com referência preservada. Revisor independente examina o commit integrado. Sem upgrade geral do OHU, commit/push, acesso à central ou mudança de autoridade de volante.
