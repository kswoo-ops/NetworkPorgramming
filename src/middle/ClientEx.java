                    BufferedImage img = ImageIO.read(stream);
                    if (img != null) {
                        return img;
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private BufferedImage createGrain() {
        BufferedImage tile = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Random random = new Random(42);
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int v = random.nextBoolean() ? 75 : 255;
                tile.setRGB(x, y, new Color(v, v, v, random.nextInt(19)).getRGB());
            }
        }
        return tile;
    }

    private class PaperPanel extends JPanel {
        PaperPanel(LayoutManager layout) {
            super(layout);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Float(1, 1,
                    Math.max(0, getWidth() - 3), Math.max(0, getHeight() - 3), 18, 18);
            gg.setColor(PAPER);
            gg.fill(shape);
            gg.setPaint(new TexturePaint(grain, new Rectangle(0, 0, 128, 128)));
            gg.fill(shape);
            gg.setColor(EDGE);
            gg.draw(shape);
            gg.dispose();
        }
    }

    private void styleButton(JButton button) {
        button.setFont(new Font("SansSerif", Font.BOLD, 13));
        button.setForeground(INK);
        button.setBackground(new Color(250, 227, 230));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE),
                BorderFactory.createEmptyBorder(7, 11, 7, 11)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private class DrawingPanel extends JPanel {
        private int pageIdx;

        public DrawingPanel(int pageIdx) {
            this.pageIdx = pageIdx;
            setOpaque(false);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (!isGameStarted || isWaitingForSwap || isResultMode || viewingPageIndex != myCurrentWriteIndex) {
                        return;
                    }
                    prevX = imageX(e.getX());
                    prevY = imageY(e.getY());
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    prevX = -1;
                    prevY = -1;
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseDragged(MouseEvent e) {
                    if (!isGameStarted || isWaitingForSwap || isResultMode || viewingPageIndex != myCurrentWriteIndex) {
                        return;
                    }
                    int x = imageX(e.getX());
                    int y = imageY(e.getY());
                    if (prevX != -1 && prevY != -1 && g2d != null && viewingPageIndex == pageIdx) {
                        g2d.setColor(currentDrawColor);
                        g2d.drawLine(prevX, prevY, x, y);
                        repaint();
                    }
                    prevX = x;
                    prevY = y;
                }
            });
        }

        private int imageX(int x) {
            BufferedImage image = sketchBook.get(pageIdx);
            return Math.max(0, Math.min(image.getWidth() - 1, x * image.getWidth() / Math.max(1, getWidth())));
        }

        private int imageY(int y) {
            BufferedImage image = sketchBook.get(pageIdx);
            return Math.max(0, Math.min(image.getHeight() - 1, y * image.getHeight() / Math.max(1, getHeight())));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (pageIdx < sketchBook.size() && sketchBook.get(pageIdx) != null) {
                g.drawImage(sketchBook.get(pageIdx), 0, 0, getWidth(), getHeight(), this);
            }
        }
    }
}