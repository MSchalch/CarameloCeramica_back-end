package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/clientes")
public class CtrlCliente {

    @Autowired
    private IFacade fachada;

    @PostMapping
    public ResponseEntity<String> salvar(@RequestBody Cliente cliente) {
        String erro = fachada.salvar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Cliente cadastrado com sucesso");
    }

    @PutMapping
    public ResponseEntity<String> alterar(@RequestBody Cliente cliente) {
        String erro = fachada.alterar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Cliente atualizado com sucesso");
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> excluir(@PathVariable Long id) {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        String erro = fachada.deletar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Cliente excluído com sucesso");
    }

    @GetMapping
    public ResponseEntity<?> consultar(@RequestParam(required = false) String termo,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        Cliente clienteFiltro = new Cliente();
        if (termo != null && !termo.trim().isEmpty()) {
            clienteFiltro.setNome(termo);
        }
        return ResponseEntity.ok(fachada.consultarPaginado(clienteFiltro, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        java.util.List<?> resultados = fachada.consultar(cliente);
        if (resultados != null && !resultados.isEmpty()) {
            return ResponseEntity.ok(resultados.get(0));
        }
        return ResponseEntity.notFound().build();
    }
}
