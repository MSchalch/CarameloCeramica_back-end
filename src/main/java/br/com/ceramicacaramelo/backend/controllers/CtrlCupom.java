package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/cupons")
public class CtrlCupom {

    @Autowired
    private IFacade fachada;

    @GetMapping("/validar/{codigo}")
    public ResponseEntity<?> validar(@PathVariable String codigo) {
        Cupom filtro = new Cupom();
        filtro.setCodigo(codigo);
        List<?> resultados = fachada.consultar(filtro);
        if (resultados != null && !resultados.isEmpty()) {
            Cupom cupom = (Cupom) resultados.get(0);
            if (cupom.getAtivo()) {
                return ResponseEntity.ok(cupom);
            }
            return ResponseEntity.badRequest().body("Este cupom já foi utilizado ou está inativo.");
        }
        return ResponseEntity.badRequest().body("Cupom não encontrado.");
    }

    @GetMapping("/cliente/{clienteId}")
    public ResponseEntity<?> listarPorCliente(@PathVariable Long clienteId) {
        Cupom filtro = new Cupom();
        br.com.ceramicacaramelo.backend.domain.Cliente c = new br.com.ceramicacaramelo.backend.domain.Cliente();
        c.setId(clienteId);
        filtro.setCliente(c);
        List<?> resultados = fachada.consultar(filtro);
        return ResponseEntity.ok(resultados != null ? resultados : List.of());
    }

    @PostMapping("/reset-testes")
    public ResponseEntity<?> resetCuponsTeste() {
        List<String> codigos = List.of("TROCA-50", "TROCA-15", "TROCA-200", "TROCA-100", "CARAMELO20", "CARAMELO10", "BEMVINDO10");
        for (String cod : codigos) {
            Cupom filtro = new Cupom();
            filtro.setCodigo(cod);
            List<?> resultados = fachada.consultar(filtro);
            if (resultados != null && !resultados.isEmpty()) {
                Cupom cupom = (Cupom) resultados.get(0);
                cupom.setAtivo(true);
                fachada.alterar(cupom);
            }
        }
        // Garantir que as peças iniciais tenham estoque suficiente para repetição de testes E2E
        br.com.ceramicacaramelo.backend.domain.Peca filtroPeca = new br.com.ceramicacaramelo.backend.domain.Peca();
        List<?> pecas = fachada.consultar(filtroPeca);
        if (pecas != null) {
            for (Object obj : pecas) {
                if (obj instanceof br.com.ceramicacaramelo.backend.domain.Peca peca) {
                    if (peca.getNome() != null && peca.getNome().contains("Teste")) {
                        continue;
                    }
                    if (peca.getEstoque() != null && peca.getEstoque() < 10) {
                        peca.setEstoque(15);
                        peca.setAtivo(true);
                        peca.setMotivoAtivacao("Reset automatico de testes");
                        peca.setCategoriaAtivacao("REPOSICAO_ESTOQUE");
                        fachada.alterar(peca);
                    }
                }
            }
        }
        return ResponseEntity.ok("Cupons e estoques de teste reativados com sucesso.");
    }
}
