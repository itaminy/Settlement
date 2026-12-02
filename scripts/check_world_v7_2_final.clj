(require '[settlement.config :as config]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as renderer]
         '[settlement.water-study :as water])

(assert config/final-polish?)
(load-file "scripts/check_wetlands_v7_2_4.clj")

(let [objects layout/initial-objects
      sprites (renderer/scene-sprites objects {:x 0 :y 0 :width 6400 :height 3200}
                                     renderer/game-scenery)
      trees (filter :resource-tree? sprites)
      bank (ns-resolve 'settlement.rendering 'study-bank)
      feather (ns-resolve 'settlement.rendering 'feathered-bank)
      dry (filter (fn [[_ y :as p]] (and (< y 56) (not (landscape/wet-cells p))))
                  @water/world-restore-cells)]
  (assert (= 27 (count (set (keep :forest-v2-variant trees)))))
  (assert (seq dry))
  (doseq [p dry
          :let [^java.awt.image.BufferedImage original (bank p nil)
                ^java.awt.image.BufferedImage smoothed (feather p nil false)
                alpha (fn [pixel] (bit-and 255 (unsigned-bit-shift-right pixel 24)))]]
    (assert (every? true? (map (fn [a b] (<= (alpha b) (alpha a)))
                               (.getRGB original 0 0 64 64 nil 0 64)
                               (.getRGB smoothed 0 0 64 64 nil 0 64)))
            p))
  (println {:tree-models 27 :dry-shore-tiles (count dry)}))
