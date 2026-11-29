# SESSION_HANDOFF

**Sessão:** 2026-11-29 (Opus 5.5, arquiteto) · visita à central (192.168.1.127) concluída.

## Estado da central
- **308 OS é a tela inicial** (launcher `br.os308.shell`, único app nosso instalado).
  - O HOME foi trocado pelo usuário no "launcher padrão" das configurações do carro da NWD (`persist.nwd.launcher.default`). Reversão: a mesma tela, "Tema do sistema".
  - O boot inicia no 308 OS; a ré mostra a câmera e volta.
- **Dados reais:**
  - portas OK; BT título/artista OK; rádio: fonte 4 e frequência 10230 (10 kHz) confirmadas;
  - `arm_ctrl_ic=1` (EQ sem MCU);
  - `AT#MA` observado (tocar/pausar).
- **ADB pelo Wi-Fi:** não volta sozinho após o reinício; o usuário religa manualmente.

## Pendências do usuário (relato 2026-11-29)
1. **Rádio:** o 308 OS não mostra a frequência (a NWD usa callback do serviço, não broadcast), e o comando abre o app da NWD.
2. **BT:** a exibição funciona; o comando abre o app da NWD.
3. **Equalizador:** sem efeito (é software e ainda não há player).
4. **Maps:** abre o app do Google.

## Próxima ação
1. Redigir o **ADR-008** a partir de NWD_REVERSE_ENGINEERING §13.7. Ordem: BT tx 23 → EQ (tx 6/31, guarda `arm_ctrl_ic==1`) → rádio só com fonte 4. Troca de fonte excluída. Precisa de aceite do usuário.
2. Implementar o BT primeiro, com guarda por descritor+tx, e depois o EQ com leitura e reversão. Validar na central com o usuário ouvindo.
3. Frequência do rádio: avaliar `RadioFeature` (o callback dispara InitFM → quadro MCU 3/2: só se a fonte já for 4).
4. Backlog: player local, modo aprender do volante, OBD ELM327, mapa.

## Testes
Sem mudança de código nesta visita. Últimos resultados: JVM 240/240 · Python 194 OK · PowerShell 171/171.
