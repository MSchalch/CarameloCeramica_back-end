package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.Pedido;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/pedidos")
public class CtrlPedido {

    @Autowired
    private IFacade fachada;

    @PostMapping
    public ResponseEntity<String> salvar(@RequestBody Pedido pedido) {
        String erro = fachada.salvar(pedido);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Pedido realizado com sucesso!");
    }

    @PutMapping
    public ResponseEntity<String> alterar(@RequestBody Pedido pedido) {
        String erro = fachada.alterar(pedido);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Pedido atualizado com sucesso!");
    }

    @GetMapping
    public ResponseEntity<?> consultar(@RequestParam(required = false) Long clienteId,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        Pedido filtro = new Pedido();
        filtro.setStatus(null);
        if (clienteId != null) {
            Cliente c = new Cliente();
            c.setId(clienteId);
            filtro.setCliente(c);
        }
        if (status != null && !status.trim().isEmpty()) {
            filtro.setStatus(status);
        }
        return ResponseEntity.ok(fachada.consultarPaginado(filtro, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Pedido filtro = new Pedido();
        filtro.setId(id);
        List<?> resultados = fachada.consultar(filtro);
        if (resultados != null && !resultados.isEmpty()) {
            return ResponseEntity.ok(resultados.get(0));
        }
        return ResponseEntity.notFound().build();
    }
}
