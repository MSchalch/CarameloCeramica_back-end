package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.dto.ChatRequisicaoDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRespostaDTO;
import br.com.ceramicacaramelo.backend.services.ServiceChatIA;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class CtrlChatIA {

    @Autowired
    private ServiceChatIA serviceChatIA;

    @PostMapping("/recomendar")
    public ResponseEntity<ChatRespostaDTO> recomendar(@RequestBody ChatRequisicaoDTO requisicao) {
        ChatRespostaDTO resposta = serviceChatIA.processarMensagem(requisicao);
        return ResponseEntity.ok(resposta);
    }

    @PostMapping("/feedback")
    public ResponseEntity<Map<String, Object>> registrarFeedback(@RequestBody Map<String, Object> payload) {
        Map<String, Object> resp = serviceChatIA.registrarFeedback(payload);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/treinar")
    public ResponseEntity<Map<String, Object>> executarTreinamento(@RequestBody(required = false) Map<String, String> payload) {
        String motivo = payload != null && payload.get("motivo") != null
                ? payload.get("motivo")
                : "Ciclo de treinamento e ajuste fino acionado manualmente";
        Map<String, Object> resp = serviceChatIA.executarTreinamentoModelo(motivo);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/treinamento-status")
    public ResponseEntity<Map<String, Object>> obterStatusTreinamento(@RequestParam(required = false) Long clienteId) {
        Map<String, Object> status = serviceChatIA.obterStatusTreinamento(clienteId);
        return ResponseEntity.ok(status);
    }

    @PutMapping("/preferencias/{clienteId}")
    public ResponseEntity<Map<String, Object>> atualizarPreferencias(
            @PathVariable Long clienteId,
            @RequestBody Map<String, String> payload
    ) {
        String preferencias = payload != null ? payload.getOrDefault("preferenciasEstilo", "") : "";
        Map<String, Object> resp = serviceChatIA.atualizarPreferenciasCliente(clienteId, preferencias);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/reset-testes")
    public ResponseEntity<Map<String, Object>> resetarTestes() {
        Map<String, Object> resp = serviceChatIA.resetarDadosTreinamentoTeste();
        return ResponseEntity.ok(resp);
    }
}
