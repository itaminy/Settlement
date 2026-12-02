(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7.clj"))
(require '[settlement.viewport :as viewport])

(def scenes
  [["04-long-gorge" [66 71] [66 66]]
   ["05-fork" [73 71] nil]
   ["06-wide-gorge" [79 73] [81 76]]
   ["07-suspension" [67 80] [67 80]]
   ["08-stone-bridge" [83 90] [83 90]]
   ["10-east-oasis" [89 79] [93 81]]
   ["10b-west-oasis" [76 88] nil]])

(defn comparison! [folder name columns samples]
  (let [width 640 height 384
        rows (quot (+ (count samples) (dec columns)) columns)
        image (BufferedImage. (* width columns) (* height rows) BufferedImage/TYPE_INT_RGB)
        g (.createGraphics image)]
    (try
      (.setFont g (java.awt.Font. "Dialog" java.awt.Font/BOLD 15))
      (doseq [[index [file caption crop]] (map-indexed vector samples)
              :let [x (* width (mod index columns)) y (* height (quot index columns))
                    source (ImageIO/read (io/file folder (str file ".png")))
                    shot (if crop (let [[u v w h] crop] (.getSubimage source u v w h)) source)
                    scale (min (/ width (double (.getWidth shot)))
                               (/ (- height 24) (double (.getHeight shot))))
                    w (int (* scale (.getWidth shot))) h (int (* scale (.getHeight shot)))]]
        (.drawImage g shot (+ x (quot (- width w) 2)) (+ y 24) w h nil)
        (.setColor g java.awt.Color/WHITE)
        (.drawString g caption (+ x 10) (+ y 17)))
      (finally (.dispose g)))
    (ImageIO/write image "png" (io/file folder (str name ".png")))))

(defn capture-canyon! [window [name [cx cy]] state prepared]
  (let [map-panel (gui/create-map-panel cx cy)
        ui (gui/create-resource-panel {})
        content (:panel (gui/create-game-content
                          map-panel ui (doto (JProgressBar.) (.setVisible false)) (JLabel.)))
        host (viewport/host content)
        image (BufferedImage. 1440 810 BufferedImage/TYPE_INT_RGB)
        graphics (.createGraphics image)]
    (try
      (gui/set-map-scenery! map-panel render/game-scenery)
      (gui/prime-map-viewport! map-panel prepared)
      (gui/update-map map-panel (:players state) (:objects state))
      (when (seq (:players state)) (gui/update-player-panels! ui state 1))
      (.setContentPane window host)
      (.setSize window 1440 810)
      (.setVisible window true)
      (.validate window)
      (.printAll host graphics)
      (ImageIO/write image "png" (io/file *output* (str name ".png")))
      (finally
        (.dispose graphics)
        (.setVisible window false)))))

(when-not (some #{"--library"} *command-line-args*)
 (let [folder (io/file "docs/previews/desert_canyon_polish_v3")]
  (binding [*output* folder]
    (when-not (some #{"--comparison-only"} *command-line-args*)
      (with-redefs [capture! capture-canyon!]
        (capture-scenes! "Settlement V7.1.2 | Desert Canyon" scenes nil))
      (overview! "01-world" [0 0 6400 6400])
      (overview! "02-southeast" [3328 3520 6400 6400])
      (let [image (ImageIO/read (io/file folder "02-southeast.png"))
            g (.createGraphics image)]
        (try
          (doseq [[cells color] [[(:walls layout/canyon-region) (java.awt.Color. 170 40 28 115)]
                                 [(:pits layout/canyon-region) (java.awt.Color. 46 29 37 200)]
                                 [(:decks layout/canyon-region) (java.awt.Color. 255 225 139 210)]]
                  [x y] cells]
            (.setColor g color)
            (.fillRect g (- (* x 16) 832) (- (* y 16) 880) 16 16))
          (finally (.dispose g)))
        (ImageIO/write image "png" (io/file folder "12-collisions.png"))))
    (comparison! folder "13-comparison" 2
                 [["../desert_canyon_polish_v2/02-southeast" "Polish V2"]
                  ["02-southeast" "Polish V3"]])))
 (shutdown-agents))
