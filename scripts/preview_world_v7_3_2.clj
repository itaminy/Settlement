(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7_3_1.clj"))

(defn- town-actors [state center]
  (if-let [[x y] (first (filter #(world/free-cell? state %) (near center 4)))]
    (assoc state :players {1 {:x x :y y :team :blue :name "Ратмир" :hp 100 :max-hp 100}})
    state))

(defn capture-town! []
  (assert config/settlement-design?)
  (let [folder (io/file "docs/previews/world_v7_3_2_medieval")
        state (world/get-world)
        frames [["03-square" [82 11] [82 11]]
                ["04-town-hall" [82 9] [82 9]]
                ["05-housing" [74 10] [74 10]]
                ["06-industry" [90 11] [90 10]]
                ["07-main-street" [76 16] [76 18]]
                ["08-main-gate" [76 22] [76 22]]
                ["09-defences" [72 21] [73 21]]
                ["10-house-scale" [78 17] [78 17]]
                ["11-storey-scale" [74 15] [74 15]]
                ["12-hall-scale" [82 10] [82 9]]]]
    (.mkdirs folder)
    (binding [*output* folder]
      (overview! "01-world" [0 0 6400 6400])
      (overview! "02-town" [4224 0 6400 1600])
      (doseq [[name center stand] frames]
        (architecture-shot! [name center (town-actors state stand)] nil)))
    (comparison! folder "13-scale-comparison" 2
                 [["../world_v7_3_2/06-housing" "Earlier V7.3.2 models"]
                  ["05-housing" "Medieval Town models"]])
    (comparison! folder "14-layout-comparison" 2
                 [["../world_v7_3_2/03-northeast" "Earlier V7.3.2 layout"]
                  ["02-town" "Medieval Town"]])))

(when-not (= ["--library"] (vec *command-line-args*))
  (capture-town!)
  (shutdown-agents))
