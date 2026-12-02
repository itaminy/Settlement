(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_canyon_region.clj"))
(require '[settlement.biome-polish :as polish])

(def polish-scenes
  [["04-gorge" [79 69] nil] ["05-confluence" [73 71] nil]
   ["06-suspension" [67 80] [67 80]] ["07-stone-bridge" [83 90] [83 90]]
   ["08-ruins" [61 72] nil] ["09-dunes" [60 67] nil] ["10-desert-plants" [90 86] nil]
   ["11-east-oasis" [90 79] nil] ["12-west-oasis" [76 88] nil]
   ["13-camp" [15 67] nil] ["14-stairs" [10 54] [10 54]]
   ["15-summit" [17 88] nil] ["16-lake-waterfall" [29 68] nil]
   ["17-snow-edge" [20 96] nil] ["18-desert-edge" [59 68] nil]])

(defn catalog! [folder name groups]
  (SwingUtilities/invokeAndWait
   (fn []
     (let [image (BufferedImage. 1200 460 BufferedImage/TYPE_INT_RGB)
           panel (proxy [javax.swing.JPanel] []
                   (paintComponent [^java.awt.Graphics2D g]
                     (.setColor g (java.awt.Color. 39 33 28))
                     (.fillRect g 0 0 1200 460)
                     (.setRenderingHint g RenderingHints/KEY_INTERPOLATION
                                        RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                     (doseq [[row group] (map-indexed vector groups)
                             :let [y (+ 32 (* row 108))]]
                       (.setColor g java.awt.Color/WHITE)
                       (.drawString g (clojure.core/name group) 18 (- y 5))
                       (doseq [[i ^BufferedImage tile] (map-indexed vector (get @polish/sheets group))]
                         (.drawImage g tile (+ 18 (* i 97)) y 72 72 nil)))))
           g (.createGraphics image)]
       (.setSize panel 1200 460)
       (try (.paint panel g) (finally (.dispose g)))
       (ImageIO/write image "png" (io/file folder (str name ".png")))))))

(when-not (some #{"--library"} *command-line-args*)
 (let [folder (io/file "docs/previews/world_v7_1_3")
      south-edge? (some #{"--south-edge"} *command-line-args*)]
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement V7.1.3" polish-scenes
                       (when south-edge? #{"15-summit" "17-snow-edge"})))
    (overview! "01-world" [0 0 6400 6400])
    (overview! "02-mountains" [0 3200 3200 6400])
    (when-not south-edge?
      (overview! "03-desert" [3328 3520 6400 6400])
      (catalog! folder "19-desert-catalog" [:sand :dry :ruins :oasis])
      (catalog! folder "20-mountain-catalog" [:rock :snow :alpine :edge])
      (comparison! folder "21-comparison" 2
                   [["../desert_canyon_polish_v3/02-southeast" "World V7.1.2"]
                    ["03-desert" "World V7.1.3"]]))
    (let [image (ImageIO/read (io/file folder "01-world.png"))
          g (.createGraphics image)]
      (try
        (doseq [[cells color] [[(:walls layout/mountain-region) (java.awt.Color. 95 135 174 130)]
                               [(:walls layout/canyon-region) (java.awt.Color. 164 58 31 130)]
                               [(:pits layout/canyon-region) (java.awt.Color. 42 25 34 180)]
                               [(:decks layout/canyon-region) (java.awt.Color. 255 225 139)]]
                [x y] cells]
          (.setColor g color)
          (.fillRect g (* x 16) (* y 16) 16 16))
        (finally (.dispose g)))
      (ImageIO/write image "png" (io/file folder "22-collisions.png")))))
 (shutdown-agents))
