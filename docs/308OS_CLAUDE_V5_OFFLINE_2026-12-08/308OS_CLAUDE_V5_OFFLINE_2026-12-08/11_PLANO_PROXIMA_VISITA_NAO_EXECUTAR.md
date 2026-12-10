# Roteiro para próxima visita — PLANEJAMENTO, SEM EXECUÇÃO AGORA

O usuário ficou sem bateria. Este arquivo destina-se apenas a **preparar** a próxima visita; não iniciar conexão nem comandos na central nesta sessão.

## Antes de sair do PC

- Registrar versão instalada de referência: vc27 HOME e vc31 Eval (último registro, pode mudar depois).
- Confirmar o candidato local final por SHA-256, assinante, flavor, ABI e marca; preservar APKs anteriores.
- Preparar roteiro de diagnóstico, adaptador/cabo, PC energizado, sessão de logs e armazenamento privado suficiente.
- Obter revisão do mecanismo de backup; se a política não permitir, não improvisar no carro.
- Diferenciar cenários de teste Eval, Launcher e sistema NWD.

## Ordem sugerida para futuro dia com energia/usuário

1. Confirmação de energia e veículo parado; usuário presente e livre de condução.
2. Confirmar identidade NWD, API25, Package Manager, HOME, `Eval` e versão real.
3. Coleta de leitura para investigar `run-as corrupt installation`, instalação com caminhos obsoletos, e saúde de banco — **sem modificar**.
4. Observações passivas OBD (três conexões elegíveis quando possível), vídeo/áudio AA e comparações de viagens/painel sincronizadas; interações apenas com carro parado.
5. Se e somente se já houver snapshot consistente documentado e revisão de operações, apresentar ao usuário o método e autorização específica para eventuais passos de escrita/parada/instalação. No caso negativo, continuar no HOME vc27.
6. Registrar e recolher evidências com privacidade; não emitir conclusão de campo sobre versão não testada.

## Condições de cancelamento

Bateria fraca, risco de perda de HOME, ADB instável, ausência de backup, mecanismo de snapshot sem revisão, divergência de versão/assinatura, segunda conexão de escrita ao DB, guardas rejeitando comandos, motorista em movimento ou qualquer regressão de ré/áudio. **Cancelar operação, não contornar.**

Endereço da central permanece registrado no runbook existente, **não é comando a ser executado agora**. O arquivo `docs/testing/VISITA_0.8.X_V4.md` mantém o gate de backup por versão. A presença de Eval não autoriza modificar launcher.
