(require '[settlement.rendering :as render])
(import '[java.awt Color] '[java.awt.image BufferedImage])

(let [source (BufferedImage. 320 320 BufferedImage/TYPE_INT_ARGB)
      layer {:x 0 :y 0 :width 320 :height 320 :foot-y 250}
      actor {:x 160 :y 146 :foot-y 220}
      draw (ns-resolve 'settlement.rendering 'draw-local-occlusion!)
      alpha (fn [^BufferedImage target x y] (bit-and 255 (bit-shift-right (.getRGB target x y) 24)))
      paint (fn [actors]
              (let [target (BufferedImage. 320 320 BufferedImage/TYPE_INT_ARGB)
                    g (.createGraphics target)]
                (try (draw g source layer actors) (finally (.dispose g)))
                target))
      g (.createGraphics source)]
  (try (.setColor g Color/WHITE) (.fillRect g 0 0 320 320) (finally (.dispose g)))
  (let [behind (paint [actor])
        front (paint [(assoc actor :foot-y 270)])
        edge (paint [(assoc actor :x -102)])
        approaching (paint [(assoc actor :foot-y 239)])]
    (assert (< (alpha behind 160 160) (alpha behind 212 160) (alpha behind 0 0)))
    (assert (< (alpha behind 160 160) (alpha approaching 160 160) 255))
    (assert (= 255 (alpha front 160 160) (alpha behind 0 0) (alpha edge 160 160)))
    (println "Local opacity ramp, depth gating and restoration passed.")))
