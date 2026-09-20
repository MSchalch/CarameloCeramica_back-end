-- ===================================================================
-- Migration V5: Seed de Clientes de Teste e 20 Peças de Cerâmica Artesanal
-- ===================================================================

-- 1. Inserção de Clientes
INSERT INTO clientes (data_cadastro, codigo_cliente, nome, genero, data_nascimento, cpf, telefone, email, senha, ranking, ativo)
VALUES 
(NOW(), 'CLI-MARINA-01', 'Marina Lima Silva', 'Feminino', '1992-05-14', '123.456.789-01', '(11) 98765-4321', 'marina.silva@email.com', '123456', 5, TRUE),
(NOW(), 'CLI-LUCAS-02', 'Lucas Mendes Oliveira', 'Masculino', '1988-11-20', '234.567.890-12', '(21) 97654-3210', 'lucas.mendes@email.com', '123456', 3, TRUE),
(NOW(), 'CLI-BEATRIZ-03', 'Beatriz Costa Rocha', 'Feminino', '1995-03-08', '345.678.901-23', '(31) 96543-2109', 'beatriz.rocha@email.com', '123456', 4, TRUE)
ON CONFLICT (email) DO NOTHING;

-- 2. Inserção de Usuários correspondentes aos Clientes para Login
INSERT INTO usuarios (data_cadastro, nome, login, senha, perfil, ativo, cliente_id)
SELECT c.data_cadastro, c.nome, c.email, c.senha, 'CLIENTE', c.ativo, c.id
FROM clientes c
WHERE c.email IN ('marina.silva@email.com', 'lucas.mendes@email.com', 'beatriz.rocha@email.com')
ON CONFLICT (login) DO NOTHING;

-- 3. Inserção de Endereços para os Clientes
-- Marina Lima Silva
INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
SELECT NOW(), 'Casa', 'Casa', 'Rua das Cerâmicas', '120', 'Pinheiros', '05422-000', 'São Paulo', 'SP', 'Brasil', 'Portão preto', 'AMBOS', id
FROM clientes WHERE email = 'marina.silva@email.com';

INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
SELECT NOW(), 'Trabalho / Ateliê', 'Apartamento', 'Av. Paulista', '1000', 'Bela Vista', '01310-100', 'São Paulo', 'SP', 'Brasil', 'Conjunto 82', 'ENTREGA', id
FROM clientes WHERE email = 'marina.silva@email.com';

-- Lucas Mendes Oliveira
INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
SELECT NOW(), 'Apartamento Copacabana', 'Apartamento', 'Avenida Atlântica', '500', 'Copacabana', '22010-000', 'Rio de Janeiro', 'RJ', 'Brasil', 'Apto 402', 'AMBOS', id
FROM clientes WHERE email = 'lucas.mendes@email.com';

-- Beatriz Costa Rocha
INSERT INTO enderecos (data_cadastro, identificacao, tipo_residencia, logradouro, numero, bairro, cep, cidade, estado, pais, observacoes, tipo_endereco, cliente_id)
SELECT NOW(), 'Residência Savassi', 'Casa', 'Rua Pernambuco', '340', 'Savassi', '30130-150', 'Belo Horizonte', 'MG', 'Brasil', 'Ao lado da praça', 'AMBOS', id
FROM clientes WHERE email = 'beatriz.rocha@email.com';

-- 4. Inserção de Cartões de Crédito para os Clientes
-- Marina Lima Silva
INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
SELECT NOW(), '5555444433334432', 'MARINA L SILVA', 'MASTERCARD', '123', TRUE, id
FROM clientes WHERE email = 'marina.silva@email.com';

INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
SELECT NOW(), '4111111111118819', 'MARINA LIMA SILVA', 'VISA', '456', FALSE, id
FROM clientes WHERE email = 'marina.silva@email.com';

-- Lucas Mendes Oliveira
INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
SELECT NOW(), '4111222233338819', 'LUCAS M OLIVEIRA', 'VISA', '789', TRUE, id
FROM clientes WHERE email = 'lucas.mendes@email.com';

-- Beatriz Costa Rocha
INSERT INTO cartoes_credito (data_cadastro, numero, nome_impresso, bandeira, codigo_seguranca, preferencial, cliente_id)
SELECT NOW(), '6363688899991092', 'BEATRIZ C ROCHA', 'ELO', '321', TRUE, id
FROM clientes WHERE email = 'beatriz.rocha@email.com';

-- 5. Inserção das 20 Peças de Cerâmica Artesanal
INSERT INTO pecas (
    data_cadastro, sku, nome, artesao_marca, categoria, tipo_argila, tipo_esmalte,
    altura, diametro, peso, volume, vai_ao_forno, vai_ao_microondas,
    grupo_precificacao, custo, margem_lucro, valor_venda, estoque, imagem_url, ativo
) VALUES 
-- --- Categoria: Bowls (4 peças) ---
(NOW(), 'CER-BWL-001', 'Bowl Terracota Rústico', 'Ateliê Caramelo', 'Bowls', 'Terracota', 'Fosco', 
 8.50, 16.00, 420.00, 650.00, TRUE, TRUE, 'Padrão', 28.00, 35.00, 65.00, 15, 
 'https://images.unsplash.com/photo-1610701596007-11502861dcfa?w=600&q=80', TRUE),

(NOW(), 'CER-BWL-002', 'Tigela Orgânica Verde Folha', 'Cerâmica da Serra', 'Bowls', 'Grés', 'Acetinado', 
 7.00, 18.50, 480.00, 750.00, TRUE, TRUE, 'Premium', 35.00, 40.00, 89.00, 12, 
 'https://images.unsplash.com/photo-1590736969955-71cc94801759?w=600&q=80', TRUE),

(NOW(), 'CER-BWL-003', 'Bowl Texturizado Areia', 'Estúdio Barro & Fogo', 'Bowls', 'Arenito', 'Rústico', 
 9.00, 15.00, 390.00, 550.00, TRUE, TRUE, 'Padrão', 25.00, 35.00, 58.00, 20, 
 'https://images.unsplash.com/photo-1578749556568-bc2c40e68b61?w=600&q=80', TRUE),

(NOW(), 'CER-BWL-004', 'Bowl Profundo Argila Shino', 'Artesã Clara Luz', 'Bowls', 'Shino', 'Craquelado', 
 10.00, 19.00, 550.00, 900.00, TRUE, TRUE, 'Exclusivo', 45.00, 45.00, 115.00, 8, 
 'https://images.unsplash.com/photo-1576020799627-aeac76d580dc?w=600&q=80', TRUE),

-- --- Categoria: Pratos (4 peças) ---
(NOW(), 'CER-PRT-005', 'Prato Raso Argila Arenito', 'Ateliê Caramelo', 'Pratos', 'Arenito', 'Acetinado', 
 2.50, 26.00, 680.00, 0.00, TRUE, TRUE, 'Padrão', 32.00, 35.00, 78.00, 25, 
 'https://images.unsplash.com/photo-1514986888952-8cd320577b68?w=600&q=80', TRUE),

(NOW(), 'CER-PRT-006', 'Prato de Sobremesa Terracota', 'Estúdio Barro & Fogo', 'Pratos', 'Terracota', 'Fosco', 
 2.00, 20.00, 410.00, 0.00, TRUE, TRUE, 'Padrão', 22.00, 35.00, 54.00, 18, 
 'https://images.unsplash.com/photo-1526434426615-1abe81efcb0b?w=600&q=80', TRUE),

(NOW(), 'CER-PRT-007', 'Prato Fundo Esmalte Turquesa', 'Cerâmica da Serra', 'Pratos', 'Grés', 'Brilhante', 
 4.50, 23.00, 560.00, 450.00, TRUE, TRUE, 'Premium', 38.00, 40.00, 92.00, 14, 
 'https://images.unsplash.com/photo-1565193566173-7a0ee3dbe261?w=600&q=80', TRUE),

(NOW(), 'CER-PRT-008', 'Prato de Pão Orgânico Marfim', 'Artesã Clara Luz', 'Pratos', 'Porcelana', 'Acetinado', 
 1.80, 16.00, 290.00, 0.00, TRUE, TRUE, 'Padrão', 18.00, 35.00, 44.00, 22, 
 'https://images.unsplash.com/photo-1603199506692-263a23a19b88?w=600&q=80', TRUE),

-- --- Categoria: Xícaras (4 peças) ---
(NOW(), 'CER-XIC-009', 'Caneca Artesanal Cacau', 'Ateliê Caramelo', 'Xícaras', 'Tabaco', 'Acetinado', 
 10.50, 8.50, 310.00, 320.00, TRUE, TRUE, 'Padrão', 20.00, 35.00, 48.00, 30, 
 'https://images.unsplash.com/photo-1514432324607-a09d9b4aefdd?w=600&q=80', TRUE),

(NOW(), 'CER-XIC-010', 'Xícara de Café Espresso Rústica', 'Estúdio Barro & Fogo', 'Xícaras', 'Terracota', 'Fosco', 
 6.00, 6.50, 150.00, 90.00, TRUE, TRUE, 'Padrão', 14.00, 35.00, 35.00, 35, 
 'https://images.unsplash.com/photo-1577937927133-66ef06acdf18?w=600&q=80', TRUE),

(NOW(), 'CER-XIC-011', 'Caneca Rústica Café & Mel', 'Cerâmica da Serra', 'Xícaras', 'Grés', 'Rústico', 
 9.50, 9.00, 340.00, 350.00, TRUE, TRUE, 'Premium', 24.00, 40.00, 62.00, 18, 
 'https://images.unsplash.com/photo-1572119865084-43c285814d63?w=600&q=80', TRUE),

(NOW(), 'CER-XIC-012', 'Xícara de Chá Japonesa Shino', 'Artesã Clara Luz', 'Xícaras', 'Shino', 'Craquelado', 
 7.50, 8.00, 220.00, 200.00, TRUE, TRUE, 'Exclusivo', 28.00, 45.00, 75.00, 10, 
 'https://images.unsplash.com/photo-1544787219-7f47ccb76574?w=600&q=80', TRUE),

-- --- Categoria: Vasos (4 peças) ---
(NOW(), 'CER-VAS-013', 'Vaso Solitário Areia & Cal', 'Ateliê Caramelo', 'Vasos', 'Arenito', 'Rústico', 
 22.00, 12.00, 850.00, 1200.00, FALSE, FALSE, 'Premium', 48.00, 40.00, 120.00, 9, 
 'https://images.unsplash.com/photo-1581783342308-f792dbdd27c5?w=600&q=80', TRUE),

(NOW(), 'CER-VAS-014', 'Vaso Orgânico Terracota Crua', 'Estúdio Barro & Fogo', 'Vasos', 'Terracota', 'Fosco', 
 18.00, 14.00, 780.00, 1500.00, FALSE, FALSE, 'Padrão', 40.00, 35.00, 98.00, 12, 
 'https://images.unsplash.com/photo-1612196808214-b8e1d6145a8c?w=600&q=80', TRUE),

(NOW(), 'CER-VAS-015', 'Cachepô Redondo Salmão Suave', 'Cerâmica da Serra', 'Vasos', 'Grés', 'Acetinado', 
 15.00, 16.00, 690.00, 1800.00, FALSE, FALSE, 'Padrão', 36.00, 35.00, 85.00, 15, 
 'https://images.unsplash.com/photo-1589985270826-4b7bb135bc9d?w=600&q=80', TRUE),

(NOW(), 'CER-VAS-016', 'Vaso Ânfora Escultural', 'Artesã Clara Luz', 'Vasos', 'Shino', 'Craquelado', 
 28.00, 18.00, 1250.00, 2500.00, FALSE, FALSE, 'Exclusivo', 75.00, 45.00, 195.00, 6, 
 'https://images.unsplash.com/photo-1578500494198-246f612d3b3d?w=600&q=80', TRUE),

-- --- Categoria: Travessas (4 peças) ---
(NOW(), 'CER-TRV-017', 'Travessa Retangular Fornada', 'Ateliê Caramelo', 'Travessas', 'Grés', 'Acetinado', 
 6.00, 32.00, 1100.00, 2200.00, TRUE, TRUE, 'Premium', 52.00, 40.00, 135.00, 10, 
 'https://images.unsplash.com/photo-1598971861713-54ad16a7e72e?w=600&q=80', TRUE),

(NOW(), 'CER-TRV-018', 'Travessa Oval Cerâmica Tabaco', 'Estúdio Barro & Fogo', 'Travessas', 'Tabaco', 'Fosco', 
 5.50, 35.00, 980.00, 1900.00, TRUE, TRUE, 'Padrão', 45.00, 35.00, 110.00, 14, 
 'https://images.unsplash.com/photo-1530595467537-0b5996c41f2d?w=600&q=80', TRUE),

(NOW(), 'CER-TRV-019', 'Prato de Servir Redondo Rústico', 'Cerâmica da Serra', 'Travessas', 'Arenito', 'Rústico', 
 4.00, 30.00, 920.00, 1400.00, TRUE, TRUE, 'Padrão', 42.00, 35.00, 99.00, 16, 
 'https://images.unsplash.com/photo-1628102491629-778571d893a3?w=600&q=80', TRUE),

(NOW(), 'CER-TRV-020', 'Petisqueira Tripla Artesanal', 'Artesã Clara Luz', 'Travessas', 'Terracota', 'Acetinado', 
 4.50, 28.00, 750.00, 800.00, TRUE, TRUE, 'Padrão', 34.00, 35.00, 82.00, 18, 
 'https://images.unsplash.com/photo-1605651202774-7d573fd3f12d?w=600&q=80', TRUE)
ON CONFLICT (sku) DO NOTHING;

-- 6. Inserção na tabela associativa peca_categorias
INSERT INTO peca_categorias (peca_id, categoria)
SELECT id, categoria FROM pecas
WHERE sku LIKE 'CER-%'
ON CONFLICT DO NOTHING;
