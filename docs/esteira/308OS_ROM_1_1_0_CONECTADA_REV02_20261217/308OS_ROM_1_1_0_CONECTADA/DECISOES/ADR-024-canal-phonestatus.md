# ADR-024 · Anunciar o canal PhoneStatus ao Android Auto

Estado: **proposta** · 2026-12-17

**Contexto.** O protocolo tem um canal que leva estado da chamada, duração, número, nome e foto do contato. O motor já reserva o número 12 e tem a definição do serviço, mas não o anuncia.

**Decisão.** Anunciar o serviço vazio, com chave desligada de fábrica. Ler só a mensagem 0x8001. Não enviar comandos por ele: atender e recusar continuam pelo Bluetooth existente.

**Risco.** Mudar a lista de serviços pode alterar o comportamento de alguma versão do Android Auto. Por isso, com a chave desligada, o anúncio tem de ser idêntico ao de hoje.

**Evidência.** Esquema no open-android-auto e uso no openauto-prodigy. **Ainda não observado no celular do Bruno.**
