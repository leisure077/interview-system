import { Input } from "antd";
import { useRouter } from "next/navigation";
import "./index.css";

interface Props {}

/**
 * 搜索条组件
 * @constructor
 */
const SearchInput = (props: Props) => {
  const router = useRouter();

  return (
    <div className="search-input">
      <Input.Search
        placeholder="搜索知识点"
        aria-label="搜索题目"
        onSearch={(value) => {
          router.push(`/questions?q=${value}`);
        }}
      />
    </div>
  );
};

export default SearchInput;
